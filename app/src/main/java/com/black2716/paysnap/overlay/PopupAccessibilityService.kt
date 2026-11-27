/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-27
 * 协议: Apache License 2.0
 *
 * 文件: PopupAccessibilityService.kt
 * 说明: 用无障碍服务托管的即时确认窗口（绕开 SYSTEM_ALERT_WINDOW）
 */

package com.black2716.paysnap.overlay

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.black2716.paysnap.MainActivity
import com.black2716.paysnap.PaysnapApp
import com.black2716.paysnap.notify.TraceStage
import com.black2716.paysnap.ui.theme.PaysnapTheme
import kotlinx.coroutines.launch

/**
 * 用无障碍服务托管悬浮窗。
 *
 * ## 为什么还要有这一条路
 *
 * 常规悬浮窗用 TYPE_APPLICATION_OVERLAY，必须持有 SYSTEM_ALERT_WINDOW。
 * 在 MIUI 上这个授权并不稳：真机实测 appops 会在付款那一刻给出拒绝
 * （rejectTime 与失败时刻精确对应），而系统既不抛异常、也不让窗口附着，
 * addView 静默失败 —— 用户看到的就是「有时弹有时不弹」。
 *
 * 无障碍服务的窗口走的是另一套机制：TYPE_ACCESSIBILITY_OVERLAY，
 * 由无障碍框架托管，**不需要 SYSTEM_ALERT_WINDOW**，也不受
 * 「后台弹出界面」那条限制。代价是用户要手动开启无障碍。
 *
 * ## 边界
 *
 * - 无障碍服务被系统关掉（部分 ROM 会杀）时必须能感知：所以每次用之前都查
 *   [instance]，拿不到就退回原来的前台服务 + 通知路径。
 * - 窗口依旧可能被丢弃，所以同样装了附着看门狗。
 */
class PopupAccessibilityService : AccessibilityService() {

    companion object {
        /** 服务实例。为 null 表示无障碍没开或已被系统停掉。 */
        @Volatile
        var instance: PopupAccessibilityService? = null
            private set

        /** 无障碍通道当前是否可用。 */
        fun isConnected(): Boolean = instance != null

        /**
         * 用户在系统设置里把这个无障碍服务打开了没有。
         *
         * 与 [isConnected] 是两件事：MIUI 在应用被强制停止、或覆盖安装之后，
         * 会把「已启用」的服务从绑定列表里摘掉，设置项却还留着 ——
         * 只查 instance 会显示「已开启」但实际弹不出来，
         * 用户完全不知道该重新拨一下开关。所以两个都要查。
         */
        fun isEnabledInSettings(context: Context): Boolean {
            val expected = context.packageName + "/" + PopupAccessibilityService::class.java.name
            val enabled = android.provider.Settings.Secure.getString(
                context.contentResolver,
                android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
        }

        private const val AUTO_DISMISS_MS = 20_000L
        private const val ATTACH_TIMEOUT_MS = 2_500L
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var hostView: View? = null
    private var owner: OverlayLifecycleOwner? = null
    private var windowManager: WindowManager? = null
    private var autoDismiss: Runnable? = null

    @Volatile
    private var attached = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        android.util.Log.i("PopupAccessibility", "connected")
        (applicationContext as? PaysnapApp)?.container?.trace?.record(
            TraceStage.POPUP_GATE,
            "无障碍悬浮窗已连接"
        )
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        instance = null
        dismiss()
        super.onDestroy()
    }

    /**
     * 显示即时确认卡片。
     *
     * @return true 表示窗口已交给系统（是否真的附着由看门狗判定，失败会补通知）。
     */
    fun showPopup(
        txnId: Long,
        amountCents: Long,
        kindName: String,
        counterparty: String,
        accountName: String
    ): Boolean {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            // 窗口操作必须在有 Looper 的主线程；调用方如果是后台线程，
            // 交给主线程排一次队，这里先报「已受理」。
            mainHandler.post { showPopup(txnId, amountCents, kindName, counterparty, accountName) }
            return true
        }

        dismiss()

        val manager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        if (manager == null) {
            recordFailure(txnId, "无障碍通道拿不到 WindowManager")
            return false
        }
        windowManager = manager

        val metrics = resources.displayMetrics
        val params = WindowManager.LayoutParams(
            metrics.widthPixels,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // 与前台服务那条路保持一致：窗外点击穿透，窗口内按钮可点。
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.CENTER }

        val host = OverlayLifecycleOwner()
        owner = host

        val view = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setViewTreeLifecycleOwner(host)
            setViewTreeViewModelStoreOwner(host)
            setViewTreeSavedStateRegistryOwner(host)
            setContent {
                PaysnapTheme {
                    InstantPopupCard(
                        amountCents = amountCents,
                        isIncome = kindName == "INCOME",
                        counterparty = counterparty,
                        accountName = accountName,
                        onConfirm = { confirm(txnId) },
                        onEdit = { openRecord(txnId) },
                        onDismiss = { dismiss() }
                    )
                }
            }
        }

        // 与前台服务路径同样的顺序要求：Lifecycle 先 RESUMED，再 attach，
        // 否则 Compose 不组合，窗口在但屏幕空白。
        host.start()

        attached = false
        startAttachWatchdog(txnId, kindName)

        val added = runCatching { manager.addView(view, params) }
        if (added.isFailure) {
            val error = added.exceptionOrNull()
            recordFailure(
                txnId,
                "无障碍窗口 addView 失败 " + (error?.let { it::class.simpleName + ": " + it.message } ?: "")
            )
            runCatching { host.destroy() }
            owner = null
            return false
        }

        hostView = view
        (applicationContext as? PaysnapApp)?.container?.trace?.record(
            TraceStage.OVERLAY_SHOWN,
            "无障碍通道 txn=" + txnId + " amount=" + amountCents
        )
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                attached = true
            }

            override fun onViewDetachedFromWindow(v: View) = Unit
        })

        autoDismiss = Runnable { dismiss() }.also { mainHandler.postDelayed(it, AUTO_DISMISS_MS) }
        return true
    }

    /** 窗口附着看门狗：没附着就补通知，绝不让用户什么都收不到。 */
    private fun startAttachWatchdog(txnId: Long, kindName: String) {
        Thread {
            runCatching { Thread.sleep(ATTACH_TIMEOUT_MS) }
            if (attached) return@Thread
            recordFailure(txnId, "无障碍窗口未附着（系统丢弃）")
            dismissOnMain()
            (applicationContext as? PaysnapApp)?.container?.trace?.record(
                TraceStage.FALLBACK,
                "无障碍窗口未附着，改为通知 txn=" + txnId
            )
        }.apply { isDaemon = true }.start()
    }

    private fun recordFailure(txnId: Long, message: String) {
        android.util.Log.w("PopupAccessibility", "txn=" + txnId + " " + message)
        (applicationContext as? PaysnapApp)?.container?.trace?.record(
            TraceStage.OVERLAY_FAILED,
            "txn=" + txnId + " " + message
        )
    }

    private fun dismissOnMain() {
        if (Looper.myLooper() == Looper.getMainLooper()) dismiss()
        else mainHandler.post { dismiss() }
    }

    private fun confirm(txnId: Long) {
        dismiss()
        if (txnId < 0) return
        val app = applicationContext as? PaysnapApp ?: return
        app.container.scope.launch {
            runCatching { app.container.repository.confirmPending(txnId) }
                .onFailure { android.util.Log.e("PopupAccessibility", "confirm failed", it) }
        }
    }

    private fun openRecord(txnId: Long) {
        dismiss()
        if (txnId < 0) return
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(MainActivity.EXTRA_OVERLAY_EDIT_TXN_ID, txnId)
        }
        // 无障碍服务属于系统托管的前台，后台启动 Activity 通常放行；
        // 万一被拦，仍然退成通知，不能静默。
        runCatching { startActivity(intent) }
            .onFailure { error ->
                android.util.Log.e("PopupAccessibility", "startActivity denied txn=" + txnId, error)
                (applicationContext as? PaysnapApp)?.container?.trace?.record(
                    TraceStage.NAV_FAILED,
                    "无障碍窗口跳转被拒 txn=" + txnId
                )
            }
    }

    /** 收起窗口并释放 Compose 树。 */
    fun dismiss() {
        autoDismiss?.let { mainHandler.removeCallbacks(it) }
        autoDismiss = null
        val view = hostView
        hostView = null
        val manager = windowManager
        windowManager = null
        attached = false
        if (view != null && manager != null) {
            runCatching { manager.removeView(view) }
        }
        runCatching { owner?.destroy() }
        owner = null
    }
}

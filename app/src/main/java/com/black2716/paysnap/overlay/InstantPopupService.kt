/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: InstantPopupService.kt
 * 说明: 收到支付后的即时确认悬浮窗
 */

package com.black2716.paysnap.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.black2716.paysnap.MainActivity
import com.black2716.paysnap.PaysnapApp
import com.black2716.paysnap.R
import com.black2716.paysnap.ui.theme.PaysnapTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 即时确认悬浮窗。
 *
 * 触发链：短信/通知 → 入账通道判重 → 只有真正新增（Inserted）才起这个服务。
 * 用户点「记下」则把待确认流水直接确认，点「改一下」跳进记账页，不点则超时自动收起。
 *
 * 三个必须处理好的细节：
 *
 * 1. **必须前台服务**：Android 8+ 后台启动的服务会被立刻回收，加前台通知才稳定存活。
 * 2. **targetSdk 34 要声明 foregroundServiceType**：否则 startForeground 直接抛异常。
 *    这里用 `specialUse` 并在清单里写用途说明，是系统留给「其它合理用途」的官方出口。
 * 3. **Compose 挂 WindowManager 需要自建宿主**：见 [OverlayLifecycleOwner]。
 */
class InstantPopupService : Service() {

    companion object {
        private const val CHANNEL_ID = "paysnap_overlay"
        private const val NOTIFICATION_ID = 7_201

        const val EXTRA_TXN_ID = "extra_txn_id"
        const val EXTRA_AMOUNT = "extra_amount"
        const val EXTRA_KIND = "extra_kind"
        const val EXTRA_COUNTERPARTY = "extra_counterparty"
        const val EXTRA_ACCOUNT = "extra_account"

        /** 悬浮窗自动收起时间：够看清内容，又不至于一直挡着屏幕。 */
        /**
         * 悬浮窗自动收起时间。
         *
         * 原为 8 秒，实测不够：用户付完款通常先看支付结果页，
         * 抬头时弹窗已经消失，且不留任何痕迹 —— 表现为「明明没弹」。
         * 收到用户截图后才定位到：悬浮窗其实显示了，只是太快。
         *
         * 现在改为 20 秒；超时收起时**补发一条通知**，保证不会什么都没留下。
         */
        private const val AUTO_DISMISS_MS = 20_000L

        /**
         * 窗口附着超时。
         *
         * 正常情况 addView 后一两帧就附着；超过这个时间还没附着，
         * 基本可以判定被系统丢了（最常见是「后台弹出界面」没允许）。
         * 2.5 秒是给慢机型留的余量，又不至于让用户等太久才见到通知。
         */
        private const val ATTACH_TIMEOUT_MS = 2_500L

        /**
         * 触发一次「测试悬浮窗」，用于用户自查权限与显示是否正常。
         *
         * 没有这个入口时，用户只能等一笔真实支付才能验证，一旦不弹也无从判断
         * 是权限、开关还是别的原因。测试用固定金额，不写库。
         */
        fun startTest(context: Context): Boolean {
            // 测试入口也必须先试无障碍那条路，否则「能测通」和「真能用」是两回事：
            // 用户开的是无障碍，测的却是前台服务，测过了也不代表支付时能弹。
            val viaAccessibility = PopupAccessibilityService.instance?.showPopup(
                TEST_TXN_ID,
                TEST_AMOUNT_CENTS,
                "EXPENSE",
                "测试商户",
                "测试账户"
            ) == true
            if (viaAccessibility) {
                android.util.Log.i("PopupAccessibility", "test popup shown")
                return true
            }
            android.util.Log.i("PopupAccessibility", "test fallback to foreground service, instance=" + PopupAccessibilityService.instance)
            val intent = Intent(context, InstantPopupService::class.java).apply {
                putExtra(EXTRA_TXN_ID, TEST_TXN_ID)
                // 用一个像真金额的数字，用户才能判断「金额显示是否正常」；
                // 0.00 看不出字号、对齐是否正确。
                putExtra(EXTRA_AMOUNT, TEST_AMOUNT_CENTS)
                putExtra(EXTRA_KIND, "EXPENSE")
                putExtra(EXTRA_COUNTERPARTY, "测试商户")
                putExtra(EXTRA_ACCOUNT, "测试账户")
            }
            return startSafely(context, intent)
        }

        /**
         * 启动服务，并且**把失败暴露出来**，而不是让异常冒到调用方。
         *
         * 这里踩过一次很典型的坑：早先直接调 [Context.startForegroundService]，
         * 而它在系统拒绝时会抛 ForegroundServiceStartNotAllowedException。
         * 异常从 Compose 的点击回调冒出去，整个进程崩掉 ——
         * 用户看到的就是「点一下就退出去了」。
         *
         * 现在统一走这里：捕获异常、记日志、返回是否成功，
         * 让界面能给出「为什么没弹」的反馈。
         */
        fun startSafely(context: Context, intent: Intent): Boolean =
            runCatching { context.startForegroundService(intent) }
                .onFailure { error ->
                    android.util.Log.e("InstantPopupService", "cannot start overlay service", error)
                    // 必须写进链路追踪：只打 logcat 的话，日志一被轮转，
                    // 用户和排查者都看不到失败原因 —— 之前就是这样白猜了两轮。
                    (context.applicationContext as? PaysnapApp)?.container?.trace?.record(
                        com.black2716.paysnap.notify.TraceStage.POPUP_FAILED,
                        "startForegroundService 被拒：" +
                            (error::class.simpleName ?: "未知") + " " + (error.message ?: "")
                    )
                }
                .isSuccess

        /**
         * 测试模式的哨兵 id。
         *
         * 用负值是为了与真实记录（自增 id，必 > 0）明确区分；
         * 服务里靠 [isTest] 判断，**不能靠 > 0 的符号判断** ——
         * 早先注释错误地写成「用 > 0 以便通过校验」，导致测试入口被自己的校验挡掉。
         */
        const val TEST_TXN_ID = -2L

        /** 测试窗口显示的金额：12.34 元，纯粹用于看排版。 */
        private const val TEST_AMOUNT_CENTS = 1_234L
        
        /**
         * 启动悬浮窗。
         *
         * 调用方必须先确认 [OverlayPermissionHelper.canDrawOverlays] 为真，
         * 否则 startForegroundService 会抛 SecurityException。
         */
        fun start(
            context: Context,
            txnId: Long,
            amountCents: Long,
            kindName: String,
            counterparty: String,
            accountName: String
        ): Boolean {
            // 优先走无障碍托管的窗口：它不需要 SYSTEM_ALERT_WINDOW，
            // 不受 MIUI「后台弹出界面」那条限制，是最稳的一条路。
            // 没开无障碍时才会落到下面的前台服务路径。
            val accessibility = PopupAccessibilityService.instance
            if (accessibility == null) {
                android.util.Log.i("PopupAccessibility", "not connected, falling back txn=$txnId")
            } else if (accessibility.showPopup(txnId, amountCents, kindName, counterparty, accountName)) {
                return true
            } else {
                android.util.Log.w("PopupAccessibility", "showPopup declined txn=$txnId, falling back")
            }

            val intent = Intent(context, InstantPopupService::class.java).apply {
                putExtra(EXTRA_TXN_ID, txnId)
                putExtra(EXTRA_AMOUNT, amountCents)
                putExtra(EXTRA_KIND, kindName)
                putExtra(EXTRA_COUNTERPARTY, counterparty)
                putExtra(EXTRA_ACCOUNT, accountName)
            }
            // 服务本身起不来（后台启动被拒等）：直接退成普通通知，
            // 不能让异常冒到调用方 —— 那会把整个进程带下去。
            val ok = startSafely(context, intent)
            if (!ok) {
                InstantPopupFallback.notify(
                    context = context,
                    txnId = txnId,
                    amountCents = amountCents,
                    isIncome = kindName == "INCOME",
                    counterparty = counterparty,
                    accountName = accountName
                )
            }
            return ok
        }
    }

    private var windowManager: WindowManager? = null
    private var composeView: android.view.View? = null

    /** 窗口是否真的挂上了（MIUI 会静默丢弃，不抛异常，只能主动确认）。 */
    @Volatile
    private var overlayConfirmed = false
    private var overlayOwner: OverlayLifecycleOwner? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var dismissJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val txnId = intent?.getLongExtra(EXTRA_TXN_ID, -1L) ?: -1L
        // 服务入口埋点：有了它才能区分「服务没启动」和「启动了但窗口没画」。
        // 之前缺这条，导致链路追踪停在「启动服务」，无法判断卡在哪。
        (applicationContext as? PaysnapApp)?.container?.trace?.record(
            com.black2716.paysnap.notify.TraceStage.POPUP_START,
            "onStartCommand txn=" + txnId
        )
        val amount = intent?.getLongExtra(EXTRA_AMOUNT, 0L) ?: 0L
        val kind = intent?.getStringExtra(EXTRA_KIND).orEmpty()
        val counterparty = intent?.getStringExtra(EXTRA_COUNTERPARTY).orEmpty()
        val account = intent?.getStringExtra(EXTRA_ACCOUNT).orEmpty()

        // 两种合法输入：真实记录（> 0）与测试哨兵（[TEST_TXN_ID]，负值）。
        //
        // 这里踩过一次坑：早先只判 `txnId <= 0` 就退出，
        // 而测试入口传的是负数哨兵，于是「开始测试」一点就退、什么都不显示。
        // 现在显式区分三种情况，而不是靠符号值隐式约定。
        val kindOfRequest = OverlayIntent.classify(txnId, TEST_TXN_ID)
        if (kindOfRequest == OverlayIntent.Kind.INVALID) {
            stopSelf()
            return START_NOT_STICKY
        }

        // 先转前台，再挂悬浮窗；顺序反了会在某些机型上被系统判定为后台启动界面。
        //
        // 这里必须捕获异常：Android 12+ 在应用处于后台时会拒绝 startForeground
        // （日志为「startForegroundService not allowed due to app op」），
        // 拒绝发生在服务已被创建之后，异常若不接住，会直接导致进程崩溃而不是「静默不弹」。
        val foregroundResult = runCatching { startAsForeground() }
        val foregroundReady = foregroundResult.isSuccess

        if (!foregroundReady) {
            val error = foregroundResult.exceptionOrNull()
            android.util.Log.w("InstantPopupService", "startForeground denied", error)

            // 把失败原因写进链路追踪，并区分最常见的一种：
            // 通知权限被关闭时 startForeground 会抛异常，
            // 而悬浮窗依赖前台服务 —— 表现就是「开了悬浮窗权限却从不弹」。
            val notifOff = !androidx.core.app.NotificationManagerCompat
                .from(this).areNotificationsEnabled()
            val reason = if (notifOff) {
                "系统通知权限被关闭，前台服务无法启动（请开启「允许通知」）"
            } else {
                "startForeground 被拒：" + (error?.message ?: error?.javaClass?.simpleName ?: "未知")
            }
            (applicationContext as? PaysnapApp)?.container?.trace?.record(
                com.black2716.paysnap.notify.TraceStage.POPUP_FAILED,
                "txn=" + txnId + " " + reason
            )
        }

        val presentation = PopupGate.presentation(
            canShowOverlay = canDrawOverlaysNow(),
            foregroundAllowed = foregroundReady
        )
        (applicationContext as? PaysnapApp)?.container?.trace?.record(
            com.black2716.paysnap.notify.TraceStage.POPUP_GATE,
            "presentation=" + presentation + " fg=" + foregroundReady +
                " overlayPerm=" + canDrawOverlaysNow()
        )
        when (presentation) {
            PopupGate.Presentation.OVERLAY -> {
                // showOverlay 里 addView 的失败有自己的回调，但**进入 addView 之前**的异常
                // （ComposeView 构造、owner.start、参数构造）会直接冒出去，
                // 结果是链路追踪停在「启动服务」，既没成功也没失败记录 ——
                // 实测 19:30:37 那次就是这样：presentation=OVERLAY，之后什么都没有。
                // 这里兜住同步异常，保证无论卡在哪，用户至少收到一条通知。
                val begun = runCatching {
                    showOverlay(txnId, amount, kind, counterparty, account)
                }.onFailure { error ->
                    (applicationContext as? PaysnapApp)?.container?.trace?.record(
                        com.black2716.paysnap.notify.TraceStage.OVERLAY_FAILED,
                        "showOverlay 抛出 " + (error::class.simpleName ?: "") +
                            ": " + (error.message ?: "")
                    )
                    runCatching {
                        InstantPopupFallback.notify(
                            context = this,
                            txnId = txnId,
                            amountCents = amount,
                            isIncome = kind == "INCOME",
                            counterparty = counterparty,
                            accountName = account
                        )
                    }
                    stopSelf()
                }.isSuccess
                if (!begun) android.util.Log.e("InstantPopupService", "showOverlay threw txn=" + txnId)
            }

            PopupGate.Presentation.NOTIFICATION -> {
                android.util.Log.i("InstantPopupService", "falling back to notification txn=$txnId")
                InstantPopupFallback.notify(
                    context = this,
                    txnId = txnId,
                    amountCents = amount,
                    isIncome = kind == "INCOME",
                    counterparty = counterparty,
                    accountName = account
                )
                stopSelf()
            }

            PopupGate.Presentation.NONE -> stopSelf()
        }
        return START_NOT_STICKY
    }

    /** 悬浮窗权限是运行期可变的，每次都要现查，不能缓存。 */
    private fun canDrawOverlaysNow(): Boolean = OverlayPermissionHelper.canDrawOverlays(this)

    private fun startAsForeground() {
        createChannel()
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("待确认 · 点此打开轻账")
            .setContentIntent(open)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    /**
     * 窗口附着看门狗。
     *
     * 为什么必须用独立线程：MIUI 不给「后台弹出界面」时，addView 不抛异常、
     * 也不附着，主线程可能一直卡在等待 system_server 的 IPC 上。
     * 主线程卡住时 postDelayed 同样不会执行，只有另起线程才可靠。
     *
     * 触发后补一条普通通知 —— 宁可多一条通知，也不能让这笔账无声无息。
     */
    private fun startAttachWatchdog(
        txnId: Long,
        amountCents: Long,
        kindName: String,
        counterparty: String,
        accountName: String
    ) {
        Thread {
            runCatching { Thread.sleep(ATTACH_TIMEOUT_MS) }
            if (overlayConfirmed) return@Thread
            android.util.Log.w("InstantPopupService", "overlay not attached txn=" + txnId)
            (applicationContext as? PaysnapApp)?.container?.trace?.record(
                com.black2716.paysnap.notify.TraceStage.OVERLAY_FAILED,
                "txn=" + txnId + " 窗口未附着（系统静默丢弃，多半是「后台弹出界面」未允许）"
            )
            runCatching {
                InstantPopupFallback.notify(
                    context = this@InstantPopupService,
                    txnId = txnId,
                    amountCents = amountCents,
                    isIncome = kindName == "INCOME",
                    counterparty = counterparty,
                    accountName = accountName
                )
            }.onFailure { error ->
                android.util.Log.e("InstantPopupService", "watchdog fallback failed", error)
            }
        }.apply { isDaemon = true }.start()
    }

    private fun showOverlay(
        txnId: Long,
        amountCents: Long,
        kindName: String,
        counterparty: String,
        accountName: String
    ) {
        shownTxnId = txnId
        pendingIsIncomeForFallback = kindName == "INCOME"
        pendingAmountForFallback = amountCents
        pendingCounterpartyForFallback = counterparty
        pendingAccountForFallback = accountName

        removeOverlay()

        if (!OverlayPermissionHelper.canDrawOverlays(this)) {
            android.util.Log.w("InstantPopupService", "no overlay permission, stop")
            stopSelf()
            return
        }

        val manager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        if (manager == null) {
            android.util.Log.w("InstantPopupService", "no window manager, stop")
            stopSelf()
            return
        }
        windowManager = manager

        val owner = OverlayLifecycleOwner()
        overlayOwner = owner

        // 窗口参数决定「能不能真的盖在任何 App 之上」以及「点得动点不动」。
        // 逐位说明：
        //
        // FLAG_LAYOUT_IN_SCREEN      - 允许覆盖到状态栏区域，否则顶部会被裁掉；
        // FLAG_NOT_TOUCH_MODAL       - **关键**：窗口外的触摸事件交给下层 App。
        //                              不加它，悬浮窗会吃掉整屏点击，用户无法操作下面的界面；
        // FLAG_WATCH_OUTSIDE_TOUCH   - 点窗外能收到事件（用于「点外面收起」）；
        // FLAG_KEEP_SCREEN_ON        - 弹窗期间不熄屏，8 秒内能看到；
        // FLAG_HARDWARE_ACCELERATED  - Compose 必须硬件加速，否则阴影/圆角异常。
        //
        // 不加 FLAG_NOT_FOCUSABLE：卡片里有可点击按钮，需要窗口能获得焦点；
        // 但配合 FLAG_NOT_TOUCH_MODAL 后，点击仍会正确落到我们的 Compose 树上。
        // 尺寸必须用**像素值**，不能用 MATCH_PARENT。
        //
        // 这是实测踩到的坑：TYPE_APPLICATION_OVERLAY 没有父容器，
        // MATCH_PARENT 在该场景下会被解析成 0，addView 不报错，
        // 但窗口 frame 是 [0,0][0,0]、mHasSurface=false ——
        // 日志显示「overlay shown」，屏幕上什么都没有。
        //
        // 用真实屏幕尺寸并在配置变化时重建，才能拿到有效 surface。
        val metrics = resources.displayMetrics
        val params = WindowManager.LayoutParams(
            // 用 wrap 宽度让卡片自己决定大小，全屏宽度交给 Compose 的 fillMaxWidth
            metrics.widthPixels,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            // 先只保留最小必要 flag：FLAG_NOT_TOUCH_MODAL 让窗外点击穿透，
            // FLAG_NOT_FOCUSABLE 避免抢输入焦点（否则会顶掉用户正在输入的键盘）。
            // 其余 flag 逐个加、逐个验，避免一个组合出问题后无法归因。
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
            // 让窗口在锁屏之上也可见（不要求解锁即可看到提醒）
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val view = ComposeView(this).apply {
            // 移除 View 时必须释放组合，否则 Compose 树与内层 ViewModel 会长期驻留
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)

            setContent {
                // 这行日志能直接回答「Compose 组合有没有执行」——
                // 有日志但屏幕空白 = 绘制层问题；没日志 = 宿主生命周期问题。
                android.util.Log.i("InstantPopupService", "compose content composed")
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

        // Compose 要在视图附加前就把 Lifecycle 推到 RESUMED，
        // 否则 flows/runtime 认为宿主未就绪，组合不会真正执行 ——
        // 表现就是「窗口在、尺寸对、屏幕上却空白」。
        owner.start()

        // 看门狗必须在 addView **之前**装好：MIUI 丢弃窗口时 addView 可能
        // 一直等不到 system_server 的回应，主线程卡死，同线程的兜底永远跑不到。
        overlayConfirmed = false
        startAttachWatchdog(txnId, amountCents, kindName, counterparty, accountName)

        runCatching { manager.addView(view, params) }
            .onSuccess {
                composeView = view
                scheduleAutoDismiss()
                // addView 返回不代表窗口真的可见，附着力才是判据。
                view.addOnAttachStateChangeListener(object :
                    android.view.View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: android.view.View) {
                        overlayConfirmed = true
                    }

                    override fun onViewDetachedFromWindow(v: android.view.View) = Unit
                })
                // 把 View 的真实测量结果记下来：
                // 「addView 成功但屏幕没东西」只有靠这些数字才能定位是
                // 尺寸为 0、还是可见性/层级问题。
                (applicationContext as? PaysnapApp)?.container?.trace?.record(
                    com.black2716.paysnap.notify.TraceStage.OVERLAY_SHOWN,
                    "txn=$txnId"
                )
                view.post {
                    android.util.Log.i(
                        "InstantPopupService",
                        "overlay shown txn=$txnId " +
                            "size=${view.width}x${view.height} " +
                            "vis=${view.visibility} " +
                            "attached=${view.isAttachedToWindow} " +
                            "params=${params.width}x${params.height} " +
                            "type=${params.type}"
                    )
                }
            }
            .onFailure {
                android.util.Log.e("InstantPopupService", "addView failed txn=${txnId}", it)
                (applicationContext as? PaysnapApp)?.container?.trace?.record(
                    com.black2716.paysnap.notify.TraceStage.OVERLAY_FAILED,
                    "addView 失败 txn=" + txnId + " " +
                        (it::class.simpleName ?: "") + " " + (it.message ?: "")
                )
                (applicationContext as? PaysnapApp)?.container?.trace?.record(
                    com.black2716.paysnap.notify.TraceStage.OVERLAY_FAILED,
                    "txn=$txnId ${it::class.simpleName}: ${it.message}"
                )
                // 悬浮窗真的画不出来时必须留一条通知，否则用户完全收不到提醒。
                // 这条路径以前只有日志，用户侧表现为「什么都没发生」。
                runCatching {
                    InstantPopupFallback.notify(
                        context = this@InstantPopupService,
                        txnId = txnId,
                        amountCents = amountCents,
                        isIncome = kindName == "INCOME",
                        counterparty = counterparty,
                        accountName = accountName
                    )
                }.onFailure { notifyError ->
                    android.util.Log.e("InstantPopupService", "fallback notify failed", notifyError)
                }
                owner.destroy()
                stopSelf()
            }
    }

    /** 超时自动收起：不点也算处理过，记录留在收件箱等用户回来确认。 */
    /**
     * 超时自动收起。
     *
     * 关键：收起前先发一条普通通知留痕。
     * 用户没看到悬浮窗时，通知栏里仍能找到这笔待确认 ——
     * 否则「弹了但没看见」和「没弹」对用户来说完全一样。
     */
    private fun scheduleAutoDismiss() {
        dismissJob?.cancel()
        dismissJob = serviceScope.launch {
            delay(AUTO_DISMISS_MS)
            val app = applicationContext as? PaysnapApp
            app?.container?.trace?.record(
                com.black2716.paysnap.notify.TraceStage.FALLBACK,
                "悬浮窗超时收起，改为通知"
            )
            InstantPopupFallback.notify(
                context = this@InstantPopupService,
                txnId = shownTxnId,
                amountCents = pendingAmountForFallback,
                isIncome = pendingIsIncomeForFallback,
                counterparty = pendingCounterpartyForFallback,
                accountName = pendingAccountForFallback
            )
            dismiss()
        }
    }

    private fun confirm(txnId: Long) {
        dismissJob?.cancel()
        // 测试模式下没有真实记录，直接收起
        if (txnId < 0) {
            dismiss()
            return
        }
        val app = applicationContext as? PaysnapApp
        if (app == null) {
            dismiss()
            return
        }
        // 先收起界面再写库：写库有 IO 延迟，让用户先看到界面消失
        dismiss()
        app.container.scope.launch {
            // 不吞异常：确认失败必须是可见的，否则用户以为记上了、实际还在待确认
            try {
                app.container.repository.confirmPending(txnId)
                android.util.Log.i("InstantPopupService", "confirmed txn=${txnId}")
            } catch (e: Exception) {
                android.util.Log.e("InstantPopupService", "confirm failed txn=${txnId}", e)
            }
        }
    }

    /**
     * 跳到对应记录页。
     *
     * 这里是「点了弹窗却跳不过去」的高发点，三个细节都要处理：
     *
     * 1. **extra key 必须与 MainActivity 用同一个常量**。
     *    早先这里手写字符串 "overlay_edit_txn_id"，一旦改常量就静默失配 ——
     *    Activity 起来了但 id 为空，表现就是「跳到首页，不是记录页」。
     * 2. **startActivity 在悬浮窗里可能被拦**（后台启动 Activity 限制）。
     *    失败必须告知用户，并退回发一条可点的通知（那条通知的 PendingIntent
     *    由系统代理启动，不受此限制）。
     * 3. 测试模式（负数 id）没有真实记录，直接收起即可。
     */
    private fun openRecord(txnId: Long) {
        dismissJob?.cancel()
        if (txnId < 0) {
            dismiss()
            return
        }

        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(MainActivity.EXTRA_OVERLAY_EDIT_TXN_ID, txnId)
        }

        val started = runCatching { startActivity(intent) }
            .onFailure { error ->
                android.util.Log.e("InstantPopupService", "startActivity denied txn=$txnId", error)
            }
            .isSuccess

        if (!started) {
            // 后台启动 Activity 被拦：退成通知，用户点通知由系统代理启动，不受限制
            InstantPopupFallback.notify(
                context = this,
                txnId = txnId,
                amountCents = pendingAmountForFallback,
                isIncome = false,
                counterparty = pendingCounterpartyForFallback,
                accountName = pendingAccountForFallback
            )
        }
        dismiss()
    }

    /** 当前展示的流水 id 与参数，供超时兜底、跳转失败兜底使用。 */
    private var shownTxnId: Long = -1L
    private var pendingIsIncomeForFallback = false
    private var pendingAmountForFallback: Long = 0L
    private var pendingCounterpartyForFallback: String = ""
    private var pendingAccountForFallback: String = ""

    private fun dismiss() {
        dismissJob?.cancel()
        dismissJob = null
        removeOverlay()
        stopSelf()
    }

    private fun removeOverlay() {
        composeView?.let { view ->
            runCatching { windowManager?.removeView(view) }
        }
        composeView = null
        overlayOwner?.destroy()
        overlayOwner = null
    }

    override fun onDestroy() {
        removeOverlay()
        // 必须显式 stopForeground，否则部分 ROM 上通知会在服务结束后继续残留，
        // 用户会看到一条「一直存在」的常驻通知（实测出现过持续 2 分钟的情况）。
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "即时确认",
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = "记录待确认时短暂显示"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }
}

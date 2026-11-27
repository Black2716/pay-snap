/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-10-31
 * 协议: Apache License 2.0
 *
 * 文件: PaysnapApp.kt
 * 说明: 应用入口与依赖容器
 */

package com.black2716.paysnap

import android.app.Application
import android.content.Context
import com.black2716.paysnap.data.AppDatabase
import com.black2716.paysnap.data.AppRepository
import com.black2716.paysnap.data.AccountType
import com.black2716.paysnap.data.IngestOutcome
import com.black2716.paysnap.ingest.IncomingTxn
import com.black2716.paysnap.data.SettingsStore
import com.black2716.paysnap.overlay.InstantPopupService
import com.black2716.paysnap.overlay.OverlayPermissionHelper
import com.black2716.paysnap.notify.PipelineTrace
import com.black2716.paysnap.notify.TraceStage
import com.black2716.paysnap.notify.UnrecognizedNotice
import com.black2716.paysnap.notify.UnrecognizedNoticeStore
import com.black2716.paysnap.overlay.PopupGate
import com.black2716.paysnap.util.displayName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(private val context: Context) {
    val database: AppDatabase = AppDatabase.build(context)
    val repository: AppRepository = AppRepository(database)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val settings = SettingsStore(context)

    /** 未识别支付通知的留存，供诊断页排查文案变体。 */
    val unrecognizedNotices = UnrecognizedNoticeStore(context)

    /** 自动记账全链路事件（送达/解析/入账/弹窗/跳转），应用内可查。 */
    val trace = PipelineTrace(context)

    /** 记录一条未能解析的支付类通知。失败不允许影响通知处理主流程。 */
    fun recordUnrecognized(packageName: String, title: String, text: String, reason: String) {
        runCatching {
            unrecognizedNotices.add(
                UnrecognizedNotice(
                    packageName = packageName,
                    title = title,
                    text = text,
                    reason = reason,
                    time = System.currentTimeMillis()
                )
            )
        }
    }

    /**
     * 自动记账落库后，按需弹出即时确认悬浮窗。
     *
     * 三道闸门缺一不可：
     * 1. 只有 [IngestOutcome.Inserted] 才弹 —— 补充与重复都说明这条已经存在，弹了纯属打扰；
     * 2. 用户在设置里打开过悬浮窗开关（默认关闭）；
     * 3. 系统悬浮窗权限仍在（用户可能随时在系统设置里关掉，不能缓存）。
     *
     * 任何一步不满足就安静返回，自动记账本身不受影响。
     */
    fun maybeShowPopup(context: Context, outcome: IngestOutcome, incoming: IncomingTxn) {
        val canShowOverlay = OverlayPermissionHelper.canDrawOverlays(context)
        val allowed = PopupGate.shouldShow(
            outcome = outcome,
            enabled = settings.popupEnabled,
            // 没权限不再阻断提示，而是让 Service 退成普通通知
            canDrawOverlays = canShowOverlay
        )
        // 显式判型而不是依赖智能转换：allowed 是个 Boolean 变量，
        // 编译器不会因为它为真就把 outcome 收窄成 Inserted。
        if (!allowed) {
            // 不弹窗时留下可查的记录：用户反馈「没弹」时，这行日志能立刻区分
            // 是「不是新增」还是「开关没开」还是「权限失效」。
            val reason = buildString {
                append("outcome=").append(outcome::class.simpleName)
                append(" 开关=").append(settings.popupEnabled)
                append(" 悬浮窗权限=").append(OverlayPermissionHelper.canDrawOverlays(context))
            }
            trace.record(TraceStage.POPUP_GATE, "不弹：$reason")
            return
        }
        val inserted = outcome as? IngestOutcome.Inserted ?: return

        // 兜底逻辑放在 Service 内部，不在这里。
        //
        // 原因是「后台被拒」有两种形态：
        // a) startForegroundService 当场抛异常 —— 这里能捕获；
        // b) 服务被创建、onStartCommand 也执行了，但 startForeground 被拒 ——
        //    异常发生在服务内部，这里感知不到。
        // 把判断挪进 Service 才能同时覆盖 a 和 b。
        trace.record(TraceStage.POPUP_GATE, "允许弹窗 txn=${inserted.txnId}")
        val ok = InstantPopupService.start(
            context = context,
            txnId = inserted.txnId,
            amountCents = incoming.amountCents,
            kindName = incoming.kind.name,
            counterparty = incoming.counterparty,
            accountName = displayNameOf(incoming.accountType)
        )
        trace.record(
            if (ok) TraceStage.POPUP_START else TraceStage.POPUP_FAILED,
            "txn=${inserted.txnId} amount=${incoming.amountCents}"
        )
    }

    private fun displayNameOf(type: AccountType): String = type.displayName()
}

class PaysnapApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.scope.launch {
            container.repository.seedIfNeeded()
        }
    }
}

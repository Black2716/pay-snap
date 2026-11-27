/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: PopupGate.kt
 * 说明: 是否应该弹出悬浮窗的判定（纯函数）
 */

package com.black2716.paysnap.overlay

import com.black2716.paysnap.data.IngestOutcome

/**
 * 悬浮窗弹出的三道闸门。
 *
 * 抽成纯函数是为了可测：这三个条件任意一个判错，后果都是用户被无意义地打断，
 * 或该提示的时候没提示。而它们本身不依赖 Android 框架，没有理由写进 Service 里测不了。
 */
object PopupGate {

    /**
     * @param outcome 入账结果。
     * @param enabled 用户是否在设置里打开了悬浮窗开关。
     * @param canDrawOverlays 系统是否仍授予悬浮窗权限。
     */
    fun shouldShow(outcome: IngestOutcome, enabled: Boolean, canDrawOverlays: Boolean): Boolean {
        // 只有真正新建的流水才提示。
        // Enrich 说明这笔之前已经记过（只是补了个字段），Duplicate 更是同一条，
        // 两者都弹窗会让「一次支付弹两次」——这正是双通道最容易出的体验事故。
        if (outcome !is IngestOutcome.Inserted) return false
        if (!enabled) return false

        // 注意：这里**不再**因为「没有悬浮窗权限」而返回 false。
        //
        // 早先的写法是 `if (!canDrawOverlays) return false`，后果是：
        // 用户没给悬浮窗权限 → 整条提示链路被掐断 → 连通知也不发 →
        // 完全收不到任何提醒，而这是最需要提醒的场景。
        // 现在把「没权限」交给 presentation() 处理：退成普通通知。
        return true
    }

    /**
     * 决定用哪种方式提醒用户。
     *
     * 为什么需要这一层：悬浮窗跑在前台服务里，而 Android 12+ 禁止应用在后台启动前台服务。
     * 支付通知到达时应用通常处于后台，此时悬浮窗**必然起不来**。
     * 普通通知没有这个限制 —— 所以「后台时退回通知」不是降级妥协，而是唯一可行的路径。
     *
     * @param canShowOverlay [shouldShow] 的结果。
     * @param foregroundAllowed 前台服务是否真的起来了（由 Service 内部回报）。
     */
    enum class Presentation {
        /** 悬浮窗，立刻盖在最上层。 */
        OVERLAY,

        /** 普通通知，进通知栏不打扰，用户方便时点开。 */
        NOTIFICATION,

        /** 不提示。 */
        NONE
    }

    /**
     * @param canShowOverlay 是否还持有悬浮窗权限。
     * @param foregroundAllowed 前台服务是否真的起来了（由 Service 内部回报）。
     *
     * 只有一种情况才完全不提示：调用方在更上游就已经判定不该提示（开关关闭 / 非新增）。
     * 到了这里，**无论缺权限还是前台服务被拒，都至少发一条普通通知** ——
     * 因为「用户以为记上了、实际没有」比「多一条通知」严重得多。
     */
    fun presentation(canShowOverlay: Boolean, foregroundAllowed: Boolean): Presentation = when {
        // 权限查询为 false 时**不要**尝试悬浮窗。
        //
        // 这里走了个来回，值得记下来：
        // 1.0.5 之前是 canShowOverlay && foregroundAllowed -> OVERLAY；
        // 1.0.6 改成只要前台服务起来就尝试，理由是查询在后台会瞬时误报。
        // 但 2026-11-27 19:41 的真机链路追踪给出了反证：
        //   presentation=OVERLAY fg=true overlayPerm=false
        // 之后再无任何记录 —— 没有「悬浮窗显示」，也没有「悬浮窗失败」。
        // 说明 MIUI 在没给「后台弹出界面」时既不抛 SecurityException、
        // 也不让它附着，addView 静默失败，靠异常兜底根本抓不到。
        // 结论：查询为 false 就必须走通知，尝试悬浮窗只会丢一次提醒。
        canShowOverlay && foregroundAllowed -> Presentation.OVERLAY
        else -> Presentation.NOTIFICATION
    }
}

/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: PopupGateTest.kt
 * 说明: 悬浮窗弹出条件测试
 */

package com.black2716.paysnap.overlay

import com.black2716.paysnap.data.AccountType
import com.black2716.paysnap.data.IngestOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 悬浮窗最容易出的体验事故是「一次支付弹两次」——
 * 短信和通知各触发一次，用户被连续打断。这里锁住闸门。
 */
class PopupGateTest {

    private val inserted = IngestOutcome.Inserted(1L)

    @Test
    fun `new transaction with everything on shows popup`() {
        assertTrue(PopupGate.shouldShow(inserted, enabled = true, canDrawOverlays = true))
    }

    @Test
    fun `enriched outcome never shows popup`() {
        // 补充说明这笔之前已记过，再弹一次就是重复打扰
        assertFalse(PopupGate.shouldShow(IngestOutcome.Enriched(1L), enabled = true, canDrawOverlays = true))
    }

    @Test
    fun `duplicate outcome never shows popup`() {
        assertFalse(PopupGate.shouldShow(IngestOutcome.Duplicate(1L), enabled = true, canDrawOverlays = true))
    }

    @Test
    fun `missing book or account never shows popup`() {
        assertFalse(PopupGate.shouldShow(IngestOutcome.NoBook, enabled = true, canDrawOverlays = true))
        assertFalse(
            PopupGate.shouldShow(
                IngestOutcome.NoAccount(AccountType.BANK),
                enabled = true,
                canDrawOverlays = true
            )
        )
    }

    @Test
    fun `disabled in settings never shows popup`() {
        assertFalse(PopupGate.shouldShow(inserted, enabled = false, canDrawOverlays = true))
    }

    /**
     * **行为已修正**：没有悬浮窗权限时，不再静默丢弃整条提示。
     *
     * 早期断言是「无权限 → 不提示」，但实测发现后果很糟：
     * 用户没给悬浮窗权限（这是常见状态），支付后**什么都收不到** ——
     * 既没有悬浮窗，也没有通知，连待确认都得自己想起来去看。
     *
     * 现在「无权限」只影响**呈现方式**（退成普通通知），不影响「要不要提示」。
     * 见 [PopupGate.presentation]。
     */
    @Test
    fun `revoked overlay permission still notifies instead of staying silent`() {
        assertTrue(
            "无权限不应阻断提示，否则用户完全收不到任何提醒",
            PopupGate.shouldShow(inserted, enabled = true, canDrawOverlays = false)
        )
        // 权限为 false 时必须走通知，不能赌「也许查询误报」。
        //
        // 2026-11-27 19:41 的真机链路追踪是反证：
        //   presentation=OVERLAY fg=true overlayPerm=false
        // 之后再无任何记录（既没有「悬浮窗显示」，也没有「悬浮窗失败」）。
        // 说明 MIUI 在没给「后台弹出界面」时既不抛异常、也不让窗口附着，
        // addView 静默失败 —— 尝试悬浮窗的代价是这条提醒彻底消失。
        assertEquals(
            PopupGate.Presentation.NOTIFICATION,
            PopupGate.presentation(canShowOverlay = false, foregroundAllowed = true)
        )
        assertEquals(
            PopupGate.Presentation.NOTIFICATION,
            PopupGate.presentation(canShowOverlay = false, foregroundAllowed = false)
        )
    }

    @Test
    fun `disabled switch stays silent`() {
        // 用户主动关掉开关，就该真的不提示
        assertFalse(PopupGate.shouldShow(inserted, enabled = false, canDrawOverlays = true))
    }

    /**
     * 回归用例：真机上发现的两个问题在这里固化。
     *
     * 1. 「记下」点了没反应、服务却停了 —— 根因是卡片用了
     *    `clickable(enabled = false)` 想吃掉点击，但那只是禁用修饰符，
     *    事件照样穿透到外层遮罩触发 onDismiss。已改用 pointerInput 消费。
     *    这是布局层问题，闸门函数测不到，但闸门必须保证「只有 Inserted 会走到
     *    显示逻辑」这条前提没被破坏。
     *
     * 2. 「改一下」跳不到记账页 —— 首次组合时 NavHost graph 尚未就绪，
     *    navigate 静默失败，且 onOverlayEditConsumed 已把 id 清掉。
     *    已改为等 backStackEntry 出现后再导航。
     */
    /**
     * 回归用例：后台时悬浮窗起不来，必须退到普通通知。
     *
     * 真实场景：微信/支付宝的支付通知到达时，App 通常不在前台。
     * Android 12+ 禁止后台启动前台服务（日志为
     * "startForegroundService not allowed due to app op"），
     * 悬浮窗必然失败 —— 此时如果什么都不做，用户就完全收不到提示。
     */
    @Test
    fun `falls back to notification when foreground service is denied`() {
        assertEquals(
            PopupGate.Presentation.NOTIFICATION,
            PopupGate.presentation(canShowOverlay = true, foregroundAllowed = false)
        )
    }

    @Test
    fun `shows overlay when foreground service is allowed`() {
        assertEquals(
            PopupGate.Presentation.OVERLAY,
            PopupGate.presentation(canShowOverlay = true, foregroundAllowed = true)
        )
    }

    @Test
    fun `presentation never returns NONE for a real inserted transaction`() {
        // 一旦进入提示流程，就必须给出一种呈现方式（悬浮窗或通知），
        // 不能因为环境限制就悄无声息地什么都不做。
        listOf(true, false).forEach { overlays ->
            listOf(true, false).forEach { fgs ->
                assertTrue(
                    "overlays=$overlays fgs=$fgs",
                    PopupGate.presentation(overlays, fgs) != PopupGate.Presentation.NONE
                )
            }
        }
    }

    @Test
    fun `only newly inserted transactions can ever reach the popup path`() {
        val allNonInserted = listOf<IngestOutcome>(
            IngestOutcome.Enriched(1L),
            IngestOutcome.Duplicate(2L),
            IngestOutcome.NoBook,
            IngestOutcome.NoAccount(AccountType.CASH)
        )
        allNonInserted.forEach { outcome ->
            assertFalse(
                "outcome=$outcome must not pop",
                PopupGate.shouldShow(outcome, enabled = true, canDrawOverlays = true)
            )
        }
        assertTrue(PopupGate.shouldShow(inserted, enabled = true, canDrawOverlays = true))
    }
}

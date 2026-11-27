/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: BankNoticeTest.kt
 * 说明: 银行 App 动账提醒解析测试
 */

package com.black2716.paysnap.notify

import com.black2716.paysnap.data.TxnKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 用户实测反馈的漏记案例：建设银行 App 的「动账提醒」通知。
 *
 * 原文（截图逐字）：
 *   标题: 动账提醒
 *   正文: 您尾号3968的储蓄账户11月26日18时22分支出人民币22.90元。
 *
 * 这类通知来自白名单外的银行 App，旧实现第一步就 return 掉了。
 * 现在改为排除法放行，靠金额+方向校验兜底。
 */
class BankNoticeTest {

    @Test
    fun `ccb mobile banking notice is recognized`() {
        val captured = PayNotificationParser.parse(
            "com.chinamworld.main",
            "动账提醒",
            "您尾号3968的储蓄账户11月26日18时22分支出人民币22.90元。"
        )
        assertEquals(2_290L, captured!!.amountCents)
        assertEquals(TxnKind.EXPENSE, captured.kind)
    }

    @Test
    fun `bank income wording is recognized`() {
        val captured = PayNotificationParser.parse(
            "com.chinamworld.main",
            "动账提醒",
            "您尾号3968的储蓄账户11月26日存入人民币5000.00元。"
        )
        assertEquals(500_000L, captured!!.amountCents)
        assertEquals(TxnKind.INCOME, captured.kind)
    }

    @Test
    fun `unrelated third party app is allowed past filter but rejected by parser`() {
        // 过滤层放行，解析层兜底：抽不出金额 → NotPayment，不进诊断缓存
        assertTrue(PayNotificationParser.looksLikeBankNotice("com.example.someshop"))
        val outcome = PayNotificationParser.parseDetailed(
            "com.example.someshop",
            "快递已签收",
            "您的包裹已放在门口"
        )
        assertTrue(outcome is PayNotificationParser.Outcome.NotPayment)
    }

    @Test
    fun `system apps are excluded from bank notice parsing`() {
        listOf(
            "com.android.systemui",
            "com.android.settings",
            "com.android.launcher3",
            "com.android.shell"
        ).forEach { pkg ->
            assertFalse("$pkg should be excluded", PayNotificationParser.looksLikeBankNotice(pkg))
        }
    }

    /**
     * 回归用例：短信应用必须被排除在通知通道之外。
     *
     * 实测踩到的坑：短信到达后会在通知栏留一条通知。若放行短信应用，
     * 同一条短信会被短信通道和通知通道各收一次；更糟的是短信通道有发送号白名单
     * （陌生号码拒绝），通知通道没有 —— 陌生号码的短信会从通知通道漏进来。
     *
     * 实测现象：13800138000 发来的「您于11月26日消费38.50元」，
     * 短信通道正确拒绝，但通知通道把它记成了 38.50 元的支出。
     */
    @Test
    fun `sms apps are excluded so messages cannot leak through notification channel`() {
        listOf(
            "com.google.android.apps.messaging",
            "com.android.mms",
            "com.samsung.android.messaging",
            "com.oneplus.mms",
            "com.coloros.mms",
            "com.heytap.mms"
        ).forEach { pkg ->
            assertFalse("$pkg must be excluded", PayNotificationParser.looksLikeBankNotice(pkg))
        }
    }

    @Test
    fun `bank app is still accepted after sms exclusion`() {
        assertTrue(PayNotificationParser.looksLikeBankNotice("com.chinamworld.main"))
        assertTrue(PayNotificationParser.looksLikeBankNotice("com.bankcomm.Bankcomm"))
    }

    @Test
    fun `bank notice without amount goes to diagnostics rather than being dropped silently`() {
        val outcome = PayNotificationParser.parseDetailed(
            "com.chinamworld.main",
            "动账提醒",
            "您尾号3968的储蓄账户发生一笔支出。"
        )
        assertTrue(
            "should be NoAmount so it is recorded for diagnosis",
            outcome is PayNotificationParser.Outcome.NoAmount
        )
    }
}

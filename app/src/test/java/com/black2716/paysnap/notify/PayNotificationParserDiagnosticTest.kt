/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: PayNotificationParserDiagnosticTest.kt
 * 说明: 未识别原因的区分逻辑测试
 */

package com.black2716.paysnap.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 诊断页能区分「不是支付通知」和「是支付但没解析出来」，
 * 否则缓存会被大量无关通知刷满，真正有用的信息反而被挤掉。
 */
class PayNotificationParserDiagnosticTest {

    @Test
    fun `unrelated notification is not recorded`() {
        // 既没有支付词也没有金额 —— 正常忽略，不该进诊断缓存
        val outcome = PayNotificationParser.parseDetailed(
            "com.tencent.mm",
            "张三",
            "在吗？晚上一起吃饭"
        )
        assertTrue(outcome is PayNotificationParser.Outcome.NotPayment)
    }

    @Test
    fun `payment keyword without amount is flagged`() {
        // 有「支付」但没有可解析金额 —— 官方改文案的典型症状，必须留证
        val outcome = PayNotificationParser.parseDetailed(
            "com.tencent.mm",
            "支付助手",
            "付款成功，详情请查看账单"
        )
        assertTrue(outcome is PayNotificationParser.Outcome.NoAmount)
    }

    @Test
    fun `text without payment word is not recorded even if it has an amount`() {
        // 「发生交易 88.00 元」有金额但没有支付类关键词 → NotPayment，不进缓存。
        //
        // 顺带说明：Outcome.NoDirection 目前是**不可达分支**。
        // 因为 paymentWords = incomeWords + expenseWords，只要命中支付词就必然能判出方向。
        // 保留它是为了将来若把「方向词」与「支付词」拆开时还有兜底，但现阶段测不到。
        val outcome = PayNotificationParser.parseDetailed(
            "com.unionpay",
            "通知",
            "您尾号4352的卡片发生交易 88.00 元"
        )
        assertTrue(outcome is PayNotificationParser.Outcome.NotPayment)
    }

    @Test
    fun `payment word always implies a direction`() {
        // 固化上述结论：有支付词就一定能判方向，因此 NoDirection 不可达
        listOf(
            "消费 10.00 元",
            "支付 10.00 元",
            "收款 10.00 元",
            "退款 10.00 元"
        ).forEach { text ->
            val outcome = PayNotificationParser.parseDetailed("com.unionpay", "通知", text)
            assertTrue(
                "text=$text should be Parsed, was $outcome",
                outcome is PayNotificationParser.Outcome.Parsed
            )
        }
    }

    @Test
    fun `well formed notification is parsed`() {
        val outcome = PayNotificationParser.parseDetailed(
            "com.unionpay",
            "支付助手：付款成功",
            "您尾号为4352的银行卡于22日16时33分消费16000.00元"
        )
        assertTrue(outcome is PayNotificationParser.Outcome.Parsed)
        assertEquals(1_600_000L, (outcome as PayNotificationParser.Outcome.Parsed).captured.amountCents)
    }

    @Test
    fun `legacy parse still returns captured or null`() {
        // 旧入口保持原语义，避免调用方被迫改签名
        assertEquals(
            null,
            PayNotificationParser.parse("com.tencent.mm", "张三", "在吗")
        )
        assertTrue(
            PayNotificationParser.parse(
                "com.unionpay",
                "支付助手",
                "您尾号为4352的银行卡于22日16时33分消费16000.00元"
            ) != null
        )
    }
}

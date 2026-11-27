/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-10-31
 * 协议: Apache License 2.0
 *
 * 文件: PayNotificationParserTest.kt
 * 说明: 支付通知解析单元测试
 */

package com.black2716.paysnap.notify

import com.black2716.paysnap.data.TxnKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PayNotificationParserTest {

    @Test
    fun `wechat collection is income`() {
        val captured = PayNotificationParser.parse(
            "com.tencent.mm",
            "微信支付",
            "微信支付收款 0.01 元"
        )
        assertEquals(1L, captured?.amountCents)
        assertEquals(TxnKind.INCOME, captured?.kind)
    }

    @Test
    fun `alipay payment is expense`() {
        val captured = PayNotificationParser.parse(
            "com.eg.android.AlipayGphone",
            "支付宝",
            "你已成功付款 12.50 元"
        )
        assertEquals(1_250L, captured?.amountCents)
        assertEquals(TxnKind.EXPENSE, captured?.kind)
    }

    @Test
    fun `regular chat message is ignored`() {
        assertNull(
            PayNotificationParser.parse("com.tencent.mm", "张三", "晚上一起吃饭吗")
        )
    }

    @Test
    fun `payment without amount is ignored`() {
        assertNull(
            PayNotificationParser.parse("com.eg.android.AlipayGphone", "支付宝", "支付成功")
        )
    }

    @Test
    fun `currency symbol amount is parsed`() {
        val captured = PayNotificationParser.parse(
            "com.tencent.mm",
            "微信支付",
            "已支付 ¥1,024.30"
        )
        assertEquals(102_430L, captured?.amountCents)
        assertEquals(TxnKind.EXPENSE, captured?.kind)
    }

    /**
     * 以下用例来自真实通知截图，不是编造的样例。
     * 云闪付那条是这次接入的直接依据。
     */

    @Test
    fun `unionpay notification parses amount without currency symbol`() {
        // 云闪付：标题「支付助手: 付款成功」，正文「您尾号为4352的银行卡于22日16时33分消费16000.00元」
        val captured = PayNotificationParser.parse(
            "com.unionpay",
            "支付助手：付款成功",
            "您尾号为4352的银行卡于22日16时33分消费16000.00元"
        )
        assertEquals(1_600_000L, captured!!.amountCents)
        assertEquals(TxnKind.EXPENSE, captured.kind)
    }

    @Test
    fun `two unionpay notifications one minute apart are both parsed`() {
        // 实测出现过 16:21 与 16:22 各一笔 12000.00，是两笔真实消费，不能被去重吞掉
        val first = PayNotificationParser.parse(
            "com.unionpay",
            "支付助手：付款成功",
            "您尾号为4352的银行卡于22日16时21分消费12000.00元"
        )
        val second = PayNotificationParser.parse(
            "com.unionpay",
            "支付助手：付款成功",
            "您尾号为4352的银行卡于22日16时22分消费12000.00元"
        )
        assertEquals(1_200_000L, first!!.amountCents)
        assertEquals(1_200_000L, second!!.amountCents)
        assertEquals(first.kind, second.kind)
    }

    @Test
    fun `wechat payment card extracts amount and counterparty`() {
        // 微信「支付消息」卡片：金额单独一行 `¥4.00`，交易对象在下一段
        val captured = PayNotificationParser.parse(
            "com.tencent.mm",
            "支付助手 付款成功",
            "¥4.00 交易对象\n西安美汁鸭 交易账户\n建设银行银联储蓄卡[3968] 查看详情"
        )
        assertEquals(400L, captured!!.amountCents)
        assertEquals(TxnKind.EXPENSE, captured.kind)
        assertTrue(captured.counterparty.contains("西安美汁鸭"))
    }

    @Test
    fun `notification without amount is rejected`() {
        assertNull(
            PayNotificationParser.parse("com.unionpay", "支付助手", "付款成功，请查看详情")
        )
    }
}

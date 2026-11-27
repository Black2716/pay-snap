/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: SmsParserTest.kt
 * 说明: 国内短信解析测试
 */
package com.black2716.paysnap.sms

import com.black2716.paysnap.data.AccountType
import com.black2716.paysnap.data.TxnKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 短信解析的失败率远高于成功率（用户手机里大部分短信不是交易），
 * 因此这里既测「能认出来」，也重点测「不该认的别认」。
 */
class SmsParserTest {

    private val ts = 1_700_000_000_000

    @Test
    fun `alipay expense sms parses amount and direction`() {
        val sms = "【支付宝】您于10月30日12:31向肯德基付款38.50元，余额宝支付。"
        val parsed = SmsParser.parse(sms, "95188", ts)
        assertNotNull(parsed)
        assertEquals(3_850L, parsed!!.amountCents)
        assertEquals(TxnKind.EXPENSE, parsed.kind)
        assertEquals(AccountType.ALIPAY, parsed.accountType)
        assertEquals(ts, parsed.time)
    }

    @Test
    fun `bank sms with ref no extracts it`() {
        val sms = "【招商银行】您账户1234于10月30日网上支付人民币128.00元，流水号2026103012345678。"
        val parsed = SmsParser.parse(sms, "95555", ts)
        assertNotNull(parsed)
        assertEquals(12_800L, parsed!!.amountCents)
        assertEquals("2026103012345678", parsed.refNo)
        assertEquals(AccountType.BANK, parsed.accountType)
    }

    @Test
    fun `income keyword wins over expense keyword`() {
        val sms = "【微信支付】您有一笔退款已到账，金额25.00元。"
        val parsed = SmsParser.parse(sms, "95107", ts)
        assertNotNull(parsed)
        assertEquals(TxnKind.INCOME, parsed!!.kind)
        assertEquals(AccountType.WECHAT, parsed.accountType)
    }

    @Test
    fun `verification code sms is rejected`() {
        val sms = "【工商银行】您的验证码是123456，请勿泄露。单笔金额500元以内免密。"
        assertNull(SmsParser.parse(sms, "95588", ts))
    }

    @Test
    fun `marketing sms is rejected`() {
        val sms = "【招商银行】尊享额度提升至50000元，回复TD退订。"
        assertNull(SmsParser.parse(sms, "95555", ts))
    }

    @Test
    fun `failed transaction is rejected`() {
        val sms = "【建设银行】您尾号1234的账户支付失败，金额99.00元，余额不足。"
        assertNull(SmsParser.parse(sms, "95533", ts))
    }

    @Test
    fun `unknown sender is rejected`() {
        val sms = "您于10月30日消费38.50元。"
        assertNull(SmsParser.parse(sms, "10086", ts))
    }

    @Test
    fun `sms without direction is rejected`() {
        val sms = "【中国银行】您尾号1234的账户发生一笔12.00元的交易。"
        assertNull(SmsParser.parse(sms, "95566", ts))
    }

    @Test
    fun `thousands separator is handled`() {
        val sms = "【平安银行】您账户支出人民币1,280.50元。"
        val parsed = SmsParser.parse(sms, "95511", ts)
        assertNotNull(parsed)
        assertEquals(128_050L, parsed!!.amountCents)
    }

    @Test
    fun `sender with plus 86 prefix is normalized`() {
        // 带国际前缀的银行服务号要去掉 +86 后再匹配
        assertEquals("工商银行", ChinaSmsPatterns.matchSender("+8695588")?.displayName)
        assertEquals("工商银行", ChinaSmsPatterns.matchSender("95588")?.displayName)
        // 普通手机号不是银行发送方，必须拒绝，否则会误记大量个人短信
        assertNull(ChinaSmsPatterns.matchSender("+8613571234567"))
        assertNull(ChinaSmsPatterns.matchSender("1234"))
    }

    @Test
    fun `amount without decimals falls back to yuan pattern`() {
        assertEquals(500L, SmsParser.extractAmount("消费 5元"))
        assertEquals(1_234L, SmsParser.extractAmount("金额12.34元"))
        assertNull(SmsParser.extractAmount("10月30日"))
    }

    @Test
    fun `quick pay wording counts as expense`() {
        // 「快捷支付」不带「支付」二字之外的支出词，容易漏判
        val sms = "【中国银行】您尾号1234账户快捷支付人民币66.00元。"
        val parsed = SmsParser.parse(sms, "95566", ts)
        assertNotNull(parsed)
        assertEquals(TxnKind.EXPENSE, parsed!!.kind)
        assertEquals(6_600L, parsed.amountCents)
    }

    @Test
    fun `auto debit wording counts as expense`() {
        val sms = "【招商银行】您账户本期自动扣款19.90元。"
        val parsed = SmsParser.parse(sms, "95555", ts)
        assertNotNull(parsed)
        assertEquals(TxnKind.EXPENSE, parsed!!.kind)
    }

    @Test
    fun `refund refunded wording counts as income`() {
        val sms = "【支付宝】您的订单已退回12.00元至余额。"
        val parsed = SmsParser.parse(sms, "95188", ts)
        assertNotNull(parsed)
        assertEquals(TxnKind.INCOME, parsed!!.kind)
    }

    @Test
    fun `city commercial bank is recognized`() {
        val sms = "【宁波银行】您账户支出50.00元。"
        val parsed = SmsParser.parse(sms, "95312", ts)
        assertNotNull(parsed)
        assertEquals("宁波银行", ChinaSmsPatterns.matchSender("95312")?.displayName)
    }

    @Test
    fun `six digit ref no is captured`() {
        val sms = "【工商银行】您账户消费128.00元，订单号20261030001。"
        val parsed = SmsParser.parse(sms, "95588", ts)
        assertNotNull(parsed)
        assertEquals("20261030001", parsed!!.refNo)
    }
}

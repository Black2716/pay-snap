/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-27
 * 协议: Apache License 2.0
 *
 * 文件: AmountAndTimeDedupeTest.kt
 * 说明: 同额交易的去重边界（回归测试）
 */

package com.black2716.paysnap.ingest

import com.black2716.paysnap.data.AccountType
import com.black2716.paysnap.data.TxnKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * 「相同金额 + 相同时间」才判重复。
 *
 * 背景：曾经用「包名+标题+正文」的内容哈希做幂等键，
 * 结果连续两笔 0.01 元微信支付被判成同一笔，第二笔被静默丢弃。
 * 漏记比多记严重得多，所以这里把边界写死。
 */
class AmountAndTimeDedupeTest {

    private fun key(amount: Long, timeMs: Long, pkg: String = "com.tencent.mm"): String =
        pkg + "|" + amount + "|" + (timeMs / 1000L)

    @Test
    fun `two payments same amount different second are distinct`() {
        val a = key(1L, 1_700_000_000_000L)
        val b = key(1L, 1_700_000_001_000L)   // 差 1 秒
        assertNotEquals("同额但不同时刻必须视为两笔", a, b)
    }

    @Test
    fun `two payments different amount same second are distinct`() {
        val a = key(1L, 1_700_000_000_000L)
        val b = key(100L, 1_700_000_000_000L)
        assertNotEquals("同一秒不同金额必须视为两笔", a, b)
    }

    @Test
    fun `redelivery within same second is treated as duplicate`() {
        val a = key(1L, 1_700_000_000_000L)
        val b = key(1L, 1_700_000_000_400L)   // 同秒内重投
        assertEquals("同一秒同额的重复投递应判重", a, b)
    }

    @Test
    fun `different package same amount and time are distinct`() {
        val a = key(50L, 1_700_000_000_000L, "com.tencent.mm")
        val b = key(50L, 1_700_000_000_000L, "com.eg.android.AlipayGphone")
        assertNotEquals("不同来源必须是两笔", a, b)
    }

    @Test
    fun `dedupe key prefixes ref no over source key`() {
        val withRef = IncomingTxn(
            channel = IngestChannel.NOTIFICATION,
            amountCents = 100,
            kind = TxnKind.EXPENSE,
            accountType = AccountType.WECHAT,
            refNo = "R123",
            sourceKey = "com.tencent.mm|100|1700000000"
        )
        assertEquals("ingest:R123", withRef.dedupeKey())
    }

    @Test
    fun `source key used when no ref no`() {
        val noRef = IncomingTxn(
            channel = IngestChannel.NOTIFICATION,
            amountCents = 100,
            kind = TxnKind.EXPENSE,
            accountType = AccountType.WECHAT,
            sourceKey = "com.tencent.mm|100|1700000000"
        )
        assertEquals("src:com.tencent.mm|100|1700000000", noRef.dedupeKey())
    }
}

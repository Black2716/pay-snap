/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: IngestDeduplicatorTest.kt
 * 说明: 双通道去重规则测试
 */
package com.black2716.paysnap.ingest

import com.black2716.paysnap.data.AccountType
import com.black2716.paysnap.data.Txn
import com.black2716.paysnap.data.TxnKind
import com.black2716.paysnap.data.TxnSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 去重规则是双通道记账的核心：判错会直接表现为「一次支付记两笔」。
 * 这里把它当成纯函数来测，不依赖 Room。
 */
class IngestDeduplicatorTest {

    private fun txn(
        id: Long = 1,
        amount: Long = 1_000,
        kind: TxnKind = TxnKind.EXPENSE,
        counterparty: String = "",
        refNo: String? = null
    ) = Txn(
        id = id,
        bookId = 1,
        accountId = 1,
        kind = kind,
        amount = amount,
        time = 0,
        counterparty = counterparty,
        refNo = refNo
    )

    private fun incoming(
        amount: Long = 1_000,
        kind: TxnKind = TxnKind.EXPENSE,
        counterparty: String = "",
        refNo: String? = null,
        channel: IngestChannel = IngestChannel.SMS
    ) = IncomingTxn(
        channel = channel,
        amountCents = amount,
        kind = kind,
        accountType = AccountType.ALIPAY,
        counterparty = counterparty,
        refNo = refNo
    )

    @Test
    fun `no match inserts`() {
        assertEquals(IngestDecision.Insert, IngestDeduplicator.decide(incoming(), null, null))
    }

    @Test
    fun `same ref no is always the same transaction`() {
        val existing = txn(id = 7, refNo = "A123456")
        val decision = IngestDeduplicator.decide(incoming(refNo = "A123456"), existing, null)
        assertTrue(decision is IngestDecision.Skip)
        assertEquals(7L, (decision as IngestDecision.Skip).target.id)
    }

    @Test
    fun `same ref no with richer counterparty enriches instead of skipping`() {
        val existing = txn(id = 7, counterparty = "", refNo = "A123456")
        val decision = IngestDeduplicator.decide(
            incoming(refNo = "A123456", counterparty = "肯德基"),
            existing,
            null
        )
        assertTrue(decision is IngestDecision.Enrich)
        assertEquals("肯德基", (decision as IngestDecision.Enrich).counterparty)
    }

    @Test
    fun `existing counterparty is never overwritten`() {
        val existing = txn(id = 7, counterparty = "用户手改的名称")
        val decision = IngestDeduplicator.decide(incoming(counterparty = "肯德基"), null, existing)
        assertTrue(decision is IngestDecision.Skip)
    }

    @Test
    fun `window match without ref no is a duplicate`() {
        val recent = txn(id = 9)
        val decision = IngestDeduplicator.decide(incoming(), null, recent)
        assertTrue(decision is IngestDecision.Skip)
        assertEquals(9L, (decision as IngestDecision.Skip).target.id)
    }

    @Test
    fun `window match can fill missing counterparty`() {
        val recent = txn(id = 9, counterparty = "")
        val decision = IngestDeduplicator.decide(
            incoming(counterparty = "美团"),
            null,
            recent
        )
        assertTrue(decision is IngestDecision.Enrich)
        assertEquals("美团", (decision as IngestDecision.Enrich).counterparty)
    }

    @Test
    fun `ref no wins over window match`() {
        val byRef = txn(id = 1, refNo = "R1")
        val recent = txn(id = 2)
        val decision = IngestDeduplicator.decide(incoming(refNo = "R1"), byRef, recent)
        assertEquals(1L, (decision as IngestDecision.Skip).target.id)
    }

    @Test
    fun `dedupe key prefers ref no then falls back to source key`() {
        assertEquals("ingest:ABC123", incoming(refNo = "ABC123").dedupeKey())
        assertNull(incoming(refNo = null).dedupeKey())
        assertNull(incoming(refNo = "   ").dedupeKey())

        // 有来源指纹时用它兜底
        val withSource = IncomingTxn(
            channel = IngestChannel.NOTIFICATION,
            amountCents = 100,
            kind = TxnKind.EXPENSE,
            accountType = AccountType.WECHAT,
            sourceKey = "com.tencent.mm|12|1700000000000"
        )
        assertEquals("src:com.tencent.mm|12|1700000000000", withSource.dedupeKey())

        // 单号优先级高于指纹
        val both = IncomingTxn(
            channel = IngestChannel.NOTIFICATION,
            amountCents = 100,
            kind = TxnKind.EXPENSE,
            accountType = AccountType.WECHAT,
            refNo = "R1",
            sourceKey = "pkg|1|2"
        )
        assertEquals("ingest:R1", both.dedupeKey())
    }

    /**
     * 回归用例：系统重复投递同一条通知必须判为重复。
     *
     * 实测：同一条微信 0.50 元通知被送达两次，因为同通道不参与窗口去重
     * （那是为了保住「两笔同额真实消费」），结果入账两次、弹两个悬浮窗。
     * 用通知的系统标识（包名 + id + postTime）做指纹，两次得到同一个键。
     */
    @Test
    fun `same notification delivered twice produces identical key`() {
        val first = IncomingTxn(
            channel = IngestChannel.NOTIFICATION,
            amountCents = 50,
            kind = TxnKind.EXPENSE,
            accountType = AccountType.WECHAT,
            sourceKey = "com.tencent.mm|2147483647|1795700974000"
        )
        val second = IncomingTxn(
            channel = IngestChannel.NOTIFICATION,
            amountCents = 50,
            kind = TxnKind.EXPENSE,
            accountType = AccountType.WECHAT,
            sourceKey = "com.tencent.mm|2147483647|1795700974000"
        )
        assertEquals(first.dedupeKey(), second.dedupeKey())
        assertEquals("src:com.tencent.mm|2147483647|1795700974000", first.dedupeKey())
    }

    @Test
    fun `summary text is trimmed and capped`() {
        val long = IncomingTxn(
            channel = IngestChannel.SMS,
            amountCents = 100,
            kind = TxnKind.EXPENSE,
            accountType = AccountType.BANK,
            rawText = "x".repeat(500)
        )
        assertEquals(120, long.summaryText().length)
    }

    @Test
    fun `window constant is five minutes`() {
        assertEquals(300_000L, IngestDeduplicator.WINDOW_MS)
    }

    /**
     * 回归用例：同通道不参与窗口去重。
     *
     * 来自云闪付真实通知——16:21 与 16:22 各一笔 12000.00，间隔 1 分钟、
     * 金额相同、方向相同，但是两笔独立消费。按窗口判重会把第二笔吞掉。
     * 窗口去重只服务于「短信 vs 通知」跨通道场景。
     */
    @Test
    fun `same channel within window is not a duplicate`() {
        // 已存的是一条短信，新来的也是短信 → 各自独立
        val existingSms = Txn(
            id = 3,
            bookId = 1,
            accountId = 1,
            kind = TxnKind.EXPENSE,
            amount = 1_200_000,
            time = 0,
            source = TxnSource.SMS
        )
        val newSms = IncomingTxn(
            channel = IngestChannel.SMS,
            amountCents = 1_200_000,
            kind = TxnKind.EXPENSE,
            accountType = AccountType.UNIONPAY
        )
        assertEquals(
            IngestDecision.Insert,
            IngestDeduplicator.decide(newSms, null, existingSms)
        )
    }

    @Test
    fun `cross channel within window is still a duplicate`() {
        // 已存的是一条通知，新来的是短信 → 同一笔支付的两条通道消息
        val existingNotification = Txn(
            id = 4,
            bookId = 1,
            accountId = 1,
            kind = TxnKind.EXPENSE,
            amount = 1_200_000,
            time = 0,
            source = TxnSource.NOTIFICATION
        )
        val newSms = IncomingTxn(
            channel = IngestChannel.SMS,
            amountCents = 1_200_000,
            kind = TxnKind.EXPENSE,
            accountType = AccountType.UNIONPAY
        )
        val decision = IngestDeduplicator.decide(newSms, null, existingNotification)
        assertTrue(decision is IngestDecision.Skip)
        assertEquals(4L, (decision as IngestDecision.Skip).target.id)
    }

    @Test
    fun `same ref no still dedupes within the same channel`() {
        // 单号是例外：即使同通道，同单号也一定是同一笔（系统重复投递）
        val existing = Txn(
            id = 5,
            bookId = 1,
            accountId = 1,
            kind = TxnKind.EXPENSE,
            amount = 100,
            time = 0,
            source = TxnSource.SMS,
            refNo = "R999"
        )
        val incoming = IncomingTxn(
            channel = IngestChannel.SMS,
            amountCents = 100,
            kind = TxnKind.EXPENSE,
            accountType = AccountType.BANK,
            refNo = "R999"
        )
        assertTrue(IngestDeduplicator.decide(incoming, existing, null) is IngestDecision.Skip)
    }
}

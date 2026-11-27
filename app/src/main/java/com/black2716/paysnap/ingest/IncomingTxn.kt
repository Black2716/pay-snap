/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: IncomingTxn.kt
 * 说明: 入账通道的统一输入模型
 */

package com.black2716.paysnap.ingest

import com.black2716.paysnap.data.AccountType
import com.black2716.paysnap.data.TxnKind
import com.black2716.paysnap.data.TxnSource

/**
 * 入账通道。
 *
 * PaySnap 有两条「自动记账」来源：读取支付通知、读取银行短信。两条通道解析结果不同、
 * 触发时机也不同（同一次支付可能两条都来），但往下走的是同一条落库链路。
 * 这个枚举只用来区分「记录从哪来」，以及在去重时决定谁可以补充谁。
 */
enum class IngestChannel(val source: TxnSource) {
    /** 来自微信 / 支付宝的支付通知（NotificationListenerService）。 */
    NOTIFICATION(TxnSource.NOTIFICATION),

    /** 来自银行或支付平台的扣款短信（SMS_RECEIVED 广播）。 */
    SMS(TxnSource.SMS)
}

/**
 * 一次待入账的支付事件。
 *
 * 两条通道都先把原始信息归一成这个结构，再由 [IngestDeduplicator] 判断是新增、
 * 补充已有记录还是丢弃重复。这样去重规则只写一份，不会出现「通知去重一套、
 * 短信去重另一套」的分叉。
 *
 * @param amountCents 金额，单位分。与 [com.black2716.paysnap.data.Txn.amount] 一致。
 * @param accountType 落账账户类型；按类型找账户，找不到则本次不入账。
 * @param refNo 交易单号 / 流水号。有它时去重最可靠（唯一索引直接命中）。
 * @param rawText 原始文本（通知正文或短信全文），用于展示与排错。
 * @param time 事件发生时间。短信取运营商时间戳，通知取本机收到时间。
 * @param counterparty 商户 / 对方名称。短信里常为空，后续可能被通知补上。
 */
data class IncomingTxn(
    val channel: IngestChannel,
    val amountCents: Long,
    val kind: TxnKind,
    val accountType: AccountType,
    val counterparty: String = "",
    val refNo: String? = null,
    val rawText: String = "",
    val time: Long = System.currentTimeMillis(),
    val sourcePackage: String? = null,
    val sender: String? = null,
    /**
     * 系统级来源标识：通知用 (包名, id, postTime)，短信用 (发送方, 时间戳)。
     *
     * 存在的理由：系统会**重复投递同一条通知**（实测同一条微信通知被送达两次，
     * 导致入账两次、弹两个悬浮窗）。没有单号时窗口去重也不适用
     * （同通道不判重是为了保住「云闪付两笔同额真实消费」）。
     * 因此需要一个稳定的来源指纹作为幂等键。
     */
    val sourceKey: String? = null
) {
    /**
     * 幂等键。
     *
     * 有单号时才生成："ingest:" + 单号。同名单号会被 txns 表上的
     * (bookId, externalId) 唯一索引挡住，这是去重的最后一道保险。
     * 没有单号时返回 null —— SQLite 的唯一索引把多个 NULL 视为互不相同，
     * 因此这些记录仍可正常插入，改由时间窗口去重兜底。
     */
    fun dedupeKey(): String? {
        refNo?.trim()?.takeIf { it.isNotEmpty() }?.let { return "ingest:" + it }
        // 没有单号时退到来源指纹。系统重复投递同一条通知会得到相同指纹，
        // 被唯一索引挡住，从而只入账一次。
        sourceKey?.trim()?.takeIf { it.isNotEmpty() }?.let { return "src:" + it }
        return null
    }

    /** 用于展示与写入 note 的文本，限制长度避免把整条短信塞进列表。 */
    fun summaryText(): String = rawText.trim().take(120)
}

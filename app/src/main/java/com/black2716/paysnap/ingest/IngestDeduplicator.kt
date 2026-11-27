/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: IngestDeduplicator.kt
 * 说明: 双通道去重判定（纯函数，可单测）
 */

package com.black2716.paysnap.ingest

import com.black2716.paysnap.data.Txn

/**
 * 一次入账请求的去重判定结果。
 *
 * 之所以不是简单的「插/不插」：同一次支付常常先来通知、后到短信，
 * 这时不该产生两条记录，也不该把后到的那条直接丢掉 —— 它可能信息更完整
 * （短信里常有单号），应当用来补充先到的那条。
 */
sealed interface IngestDecision {

    /** 没有任何相同记录，插入新流水。 */
    data object Insert : IngestDecision

    /**
     * 已存在同一笔支付，用本次信息补充其缺失字段。
     *
     * @param target 被补充的那条已有流水。
     * @param counterparty 可以填入的对方名称；null 表示本次没有更好的信息。
     */
    data class Enrich(val target: Txn, val counterparty: String?) : IngestDecision

    /** 已存在同一笔支付且本次没有新增信息，直接丢弃。 */
    data class Skip(val target: Txn) : IngestDecision
}

/**
 * 双通道去重规则。
 *
 * 判定顺序（先严格后宽松）：
 * 1. 单号精确匹配：只要单号相同就是同一笔，无条件命中（同通道也适用）。
 * 2. **同通道不参与时间窗口去重** —— 见 [isSameChannel]。
 * 3. 时间窗口 + 类型 + 金额：[WINDOW_MS] 内、收支方向相同、金额完全相同，
 *    视为同一笔支付的另一条通道消息。
 * 4. 都不命中则插入。
 *
 * **为什么同通道要去掉窗口去重**（这是实测数据逼出来的）：
 * 云闪付真实通知出现过「16:21 消费 12000.00」和「16:22 消费 12000.00」两笔，
 * 间隔 1 分钟、金额相同、方向相同 —— 如果按窗口判重，第二笔会被当成重复丢掉，
 * 而它其实是另一笔真实消费。同一通道重复投递同一条通知的概率极低
 * （系统只在重发/更新通知时才会），用窗口去重得不偿失。
 *
 * 窗口去重只解决「跨通道」（短信 vs 通知）的问题，这是它唯一的用武之地。
 *
 * 这里刻意做成不碰数据库的纯函数：规则本身是业务核心，必须能脱离 Android 环境测试。
 */
object IngestDeduplicator {

    /** 跨通道去重的时间窗口（毫秒）。 */
    const val WINDOW_MS: Long = 5 * 60 * 1000L

    /**
     * @param incoming 本次待入账事件。
     * @param byRef 按单号查到的已有记录（由调用方用 dedupeKey 查询）；无单号时传 null。
     * @param recent 时间窗口内类型与金额都相同的最近一条记录；没有则传 null。
     */
    fun decide(incoming: IncomingTxn, byRef: Txn?, recent: Txn?): IngestDecision {
        // 1. 单号命中：同一笔，看是否还有可补充的信息
        if (byRef != null) {
            val counterparty = richerCounterparty(byRef.counterparty, incoming.counterparty)
            return if (counterparty != null) {
                IngestDecision.Enrich(byRef, counterparty)
            } else {
                IngestDecision.Skip(byRef)
            }
        }

        // 2. 同通道：窗口内的同额记录也是各自独立的真实消费，不能判重
        if (recent != null && isSameChannel(recent, incoming)) {
            return IngestDecision.Insert
        }

        // 3. 跨通道时间窗口命中
        if (recent != null) {
            val counterparty = richerCounterparty(recent.counterparty, incoming.counterparty)
            return if (counterparty != null) {
                IngestDecision.Enrich(recent, counterparty)
            } else {
                IngestDecision.Skip(recent)
            }
        }

        // 3. 全新记录
        return IngestDecision.Insert
    }

    /**
     * 已有记录与本次是否来自同一通道。
     *
     * 用 [Txn.source] 与本次的 [IngestChannel.source] 比对即可：
     * 通知通道写 NOTIFICATION，短信通道写 SMS，两者天然可区分。
     */
    private fun isSameChannel(existing: Txn, incoming: IncomingTxn): Boolean =
        existing.source == incoming.channel.source

    /**
     * 判断本次能否给出比已有记录更好的对方名称。
     *
     * 规则：已有为空而本次有值 → 用本次的；已有非空 → 保持原样（可能是用户手改过的）。
     * 短信文本里的商户往往是全称，而通知里是简称，这里不做智能取舍，
     * 一律以「先到者非空即保留」为准，避免覆盖用户认知。
     */
    private fun richerCounterparty(existing: String, incoming: String): String? {
        val candidate = incoming.trim()
        if (candidate.isEmpty()) return null
        if (existing.isNotBlank()) return null
        return candidate
    }
}

/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: SmsParser.kt
 * 说明: 银行/支付短信的金额、单号与方向解析
 */

package com.black2716.paysnap.sms

import com.black2716.paysnap.data.TxnKind
import com.black2716.paysnap.ingest.IngestChannel
import com.black2716.paysnap.ingest.IncomingTxn
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * 短信解析器。
 *
 * 只处理「看起来像一笔真实交易」的短信，分四个阶段：识别发送方 → 排除噪声与失败态 →
 * 判断收支方向 → 抽取金额与单号。任一阶段失败都返回 null（调用方据此静默忽略）。
 *
 * 解析失败是常态而不是异常：用户手机里大部分短信都不是交易通知，
 * 因此不抛异常、不打日志噪音，这也是这个类刻意不依赖 Android 框架的原因 —— 可以直接单测。
 */
object SmsParser {

    /**
     * 金额匹配。
     *
     * 覆盖国内常见写法：
     * - 人民币 12.34 元 / 人民币12.34元
     * - ¥12.34 / ￥12.34
     * - 12.34元 / 12.34 元
     * - 金额：12.34 / 交易金额12.34
     * 千分位一并处理。
     */
    private val AMOUNT_REGEX = Regex("""(?:人民币|金额|¥|￥|RMB)?\s*([0-9][0-9,]*\.[0-9]{2})\s*元?""")

    /** 没有小数点的写法兜底，避免把卡号、日期当成金额。 */
    private val AMOUNT_INT_REGEX = Regex("""([0-9][0-9,]{0,8})\s*元""")

    /**
     * 单号匹配。
     *
     * 各家银行叫法不同：流水号 / 交易单号 / 订单号 / 凭证号 / 参考号 / 交易序号。
     * 单号是去重最可靠的依据，抽到了就能跨通道精确匹配。
     */
    private val REF_REGEX = Regex("""(?:流水号|交易单号|订单号|凭证号|参考号|交易序号|交易编号)[:：]?\s*([A-Za-z0-9\-]{6,32})""")

    /**
     * 解析一条短信。
     *
     * @param body 短信正文（多段短信应先由调用方拼接完整）。
     * @param address 发送方号码。
     * @param timestamp 运营商时间戳；必须传入真实时间，不要用收到时间。
     * @return 解析成功返回可入账事件；不是交易短信则返回 null。
     */
    fun parse(body: String, address: String?, timestamp: Long): IncomingTxn? {
        val text = body.trim()
        if (text.length < 8) return null

        // 1. 发送方必须是已知的银行/支付平台
        val sender = ChinaSmsPatterns.matchSender(address) ?: return null

        // 2. 噪声与失败态直接丢弃（验证码短信里也有金额，必须先排除）
        if (ChinaSmsPatterns.isNoise(text)) return null
        if (ChinaSmsPatterns.isFailure(text)) return null

        // 3. 收支方向
        val direction = ChinaSmsPatterns.direction(text) ?: return null
        val kind = when (direction) {
            ChinaSmsPatterns.Direction.EXPENSE -> TxnKind.EXPENSE
            ChinaSmsPatterns.Direction.INCOME -> TxnKind.INCOME
        }

        // 4. 金额：优先带小数点的写法（最可靠），退化为「X 元」
        val amountCents = extractAmount(text) ?: return null
        if (amountCents <= 0) return null

        // 5. 单号（可能没有）
        val refNo = REF_REGEX.find(text)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }

        return IncomingTxn(
            channel = IngestChannel.SMS,
            amountCents = amountCents,
            kind = kind,
            accountType = sender.accountType,
            counterparty = "", // 短信正文里的商户名格式不统一，交由后续通知补充或用户手填
            refNo = refNo,
            rawText = text,
            time = timestamp,
            sender = address
        )
    }

    /**
     * 抽取金额并转成分。
     *
     * 先匹配带小数的写法，再退回整数「X 元」。
     * 之所以不用一个宽泛的数字匹配：卡号后四位、日期（10月30日）都会被误吞。
     */
    internal fun extractAmount(text: String): Long? {
        val raw = AMOUNT_REGEX.find(text)?.groupValues?.getOrNull(1)
            ?: AMOUNT_INT_REGEX.find(text)?.groupValues?.getOrNull(1)
            ?: return null
        val normalized = raw.replace(",", "").trim()
        if (normalized.isEmpty()) return null
        return runCatching {
            BigDecimal(normalized).movePointRight(2)
                .setScale(0, RoundingMode.HALF_UP)
                .toLong()
        }.getOrNull()?.takeIf { it > 0 }
    }
}

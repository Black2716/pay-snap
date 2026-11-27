/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: ChinaSmsPatterns.kt
 * 说明: 国内支付与银行短信的发送方与关键词规则
 */

package com.black2716.paysnap.sms

import com.black2716.paysnap.data.AccountType

/**
 * 一条短信的发送方归类结果。
 *
 * @param accountType 该发送方对应的落账账户类型。
 * @param displayName 展示用名称（银行名或支付平台名）。
 */
data class SmsSender(val accountType: AccountType, val displayName: String)

/**
 * 国内支付平台与银行的短信规则。
 *
 * 与海外实现不同，国内短信没有统一模板：支付宝/微信有相对固定的措辞，
 * 各家银行各写各的，还夹杂营销与验证码短信。因此这里分三层处理：
 *
 * 1. [SENDERS]：按发送号码前缀识别来源。号码比正文可靠得多 —— 正文会被模板改版，
 *    号码基本不变。
 * 2. [NOISE_KEYWORDS]：命中即丢弃。验证码、营销、额度、分期这类短信数字很多，
 *    不预先排除会大量误记。
 * 3. [EXPENSE_KEYWORDS] / [INCOME_KEYWORDS]：判断收支方向。
 *
 * 规则刻意写成数据而不是散落在正则里，方便后续按需增删而不动解析逻辑。
 */
object ChinaSmsPatterns {

    /** 短信来源。 */
    data class SenderEntry(val prefix: String, val sender: SmsSender)

    /**
     * 发送号码前缀 → 来源。
     *
     * 用前缀而不是全等：银行服务号常带地区后缀（如 95588 会以 95588、10695588 出现）。
     */
    private val SENDERS: List<SenderEntry> = listOf(
        // 支付平台
        SenderEntry("95188", SmsSender(AccountType.ALIPAY, "支付宝")),
        SenderEntry("95107", SmsSender(AccountType.WECHAT, "微信支付")),
        // 银联短信统一走 95516，比各家银行的号码整齐得多
        SenderEntry("95516", SmsSender(AccountType.UNIONPAY, "云闪付")),
        SenderEntry("1069033", SmsSender(AccountType.WECHAT, "微信支付")),

        // 六大行
        SenderEntry("95588", SmsSender(AccountType.BANK, "工商银行")),
        SenderEntry("95533", SmsSender(AccountType.BANK, "建设银行")),
        SenderEntry("95599", SmsSender(AccountType.BANK, "农业银行")),
        SenderEntry("95566", SmsSender(AccountType.BANK, "中国银行")),
        SenderEntry("95559", SmsSender(AccountType.BANK, "交通银行")),
        SenderEntry("95580", SmsSender(AccountType.BANK, "邮储银行")),

        // 股份制银行
        SenderEntry("95555", SmsSender(AccountType.BANK, "招商银行")),
        SenderEntry("95558", SmsSender(AccountType.BANK, "中信银行")),
        SenderEntry("95528", SmsSender(AccountType.BANK, "浦发银行")),
        SenderEntry("95568", SmsSender(AccountType.BANK, "民生银行")),
        SenderEntry("95561", SmsSender(AccountType.BANK, "兴业银行")),
        SenderEntry("95595", SmsSender(AccountType.BANK, "光大银行")),
        SenderEntry("95511", SmsSender(AccountType.BANK, "平安银行")),
        SenderEntry("95577", SmsSender(AccountType.BANK, "华夏银行")),
        SenderEntry("95508", SmsSender(AccountType.BANK, "广发银行")),

        // 城商行与互联网银行（国内常用，且短信格式相对固定）
        SenderEntry("95302", SmsSender(AccountType.BANK, "北京银行")),
        SenderEntry("95594", SmsSender(AccountType.BANK, "上海银行")),
        SenderEntry("95312", SmsSender(AccountType.BANK, "宁波银行")),
        SenderEntry("96000", SmsSender(AccountType.BANK, "江苏银行")),
        SenderEntry("95308", SmsSender(AccountType.BANK, "浙商银行")),
        SenderEntry("95337", SmsSender(AccountType.BANK, "微众银行")),
        SenderEntry("95188", SmsSender(AccountType.ALIPAY, "支付宝"))
    )

    /**
     * 命中任一关键词即判定为非交易短信，直接丢弃。
     *
     * 「验证码」类最危险："您的验证码是 123456，金额 500 元以内免密" 这种正文里
     * 同时有验证码和金额，不排除会被误记成一笔支出。
     */
    private val NOISE_KEYWORDS: List<String> = listOf(
        "验证码", "校验码", "动态码", "激活码",
        "额度提升", "提额", "贷款", "分期", "理财推荐",
        "退订", "回复TD", "回复T退订", "活动", "优惠券", "立减金", "积分兑换",
        "风险提示", "中奖", "抽奖", "邀请"
    )

    /** 明确的失败态，说明这笔钱没有真正发生。 */
    private val FAILURE_KEYWORDS: List<String> = listOf(
        "交易失败", "支付失败", "扣款失败", "转账失败", "已撤销",
        "余额不足", "未成功", "交易关闭", "订单已取消"
    )

    /** 支出方向关键词。 */
    val EXPENSE_KEYWORDS: List<String> = listOf(
        "支出", "消费", "付款", "支付", "扣款", "转出", "取款", "取现",
        "已付", "付款成功"
    )

    /** 收入方向关键词。 */
    val INCOME_KEYWORDS: List<String> = listOf(
        "收入", "存入", "转入", "收款", "入账", "到账", "退款", "红包",
        "工资", "代发", "报销", "退回", "已返还"
    )

    /**
     * 支出方向的补充词。
     *
     * 单独列出是因为它们只表示「钱出去了」，不与上面那批混在一起便于审阅：
     * - "消费" 支付宝常用；"快捷支付" 银行常用；"代扣" 表示自动续费。
     */
    private val EXTRA_EXPENSE_KEYWORDS: List<String> = listOf(
        "快捷支付", "代扣", "自动扣款", "扣费", "划出", "减去"
    )

    /** 是否为可识别的发送方；命中返回其归属。 */
    fun matchSender(address: String?): SmsSender? {
        val raw = address?.trim().orEmpty()
        if (raw.isEmpty()) return null
        // 去掉 +86 前缀、空格与短横线
        val normalized = raw.removePrefix("+86").replace(" ", "").replace("-", "")
        return SENDERS.firstOrNull { it.prefix.isNotEmpty() && normalized.startsWith(it.prefix) }?.sender
    }

    /** 是否应作为噪声丢弃。 */
    fun isNoise(body: String): Boolean = NOISE_KEYWORDS.any { body.contains(it) }

    /** 是否为失败/撤销类短信。 */
    fun isFailure(body: String): Boolean = FAILURE_KEYWORDS.any { body.contains(it) }

    /**
     * 判断收支方向。
     *
     * 先判收入再判支出："退款已入账" 同时含「入账」与「退款」，应算收入；
     * 而 "消费退款" 这种歧义写法按收入处理也更符合用户直觉（钱回来了）。
     */
    fun direction(body: String): Direction? = when {
        INCOME_KEYWORDS.any { body.contains(it) } -> Direction.INCOME
        EXPENSE_KEYWORDS.any { body.contains(it) } -> Direction.EXPENSE
        EXTRA_EXPENSE_KEYWORDS.any { body.contains(it) } -> Direction.EXPENSE
        else -> null
    }

    enum class Direction { EXPENSE, INCOME }
}

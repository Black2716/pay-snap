/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-10-31
 * 协议: Apache License 2.0
 *
 * 文件: PayNotificationParser.kt
 * 说明: 支付通知文本解析
 */

package com.black2716.paysnap.notify

import com.black2716.paysnap.data.TxnKind
import java.math.BigDecimal
import java.math.RoundingMode

object PayNotificationParser {

    /**
     * @param refNo 交易单号。通知正文里偶尔会带（如"订单号 2026..."），
     *              抽到就能与短信通道精确去重；抽不到时为 null，改走时间窗口匹配。
     * @param counterparty 商户名。云闪付、支付宝的通知里常带（"交易对象 XXX"），
     *                     能抽出来就直接用，不必等用户手填。
     */
    data class Captured(
        val amountCents: Long,
        val kind: TxnKind,
        val text: String,
        val refNo: String? = null,
        val counterparty: String = ""
    )

    /**
     * 金额匹配。
     *
     * 三种真实写法（来自实测通知，不是猜的）：
     * - 云闪付：`您尾号为4352的银行卡于22日16时33分消费16000.00元` → 数字+元，且无货币符号
     * - 微信  ：`¥4.00` 单独一行                                          → 只有符号+数字
     * - 支付宝：`支付了 38.50 元`
     *
     * 所以既要有「数字跟着元」，也要有「符号跟着数字」，两者都要能命中。
     */
    private val yuanRegex = Regex("""([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*元""")
    private val symbolRegex = Regex("""[¥￥]\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""")

    /**
     * 收支方向词。
     *
     * **`消费` / `付款成功` 必须在内**：云闪付的通知标题是「支付助手: 付款成功」，
     * 正文是「…消费 16000.00 元」。如果只认「支付」二字，
     * 「付款成功」能命中但「消费」命不中，容易在多行正文拼接后产生歧义。
     */
    /**
     * 收入方向词。
     *
     * 「存入」是银行 App 动账提醒的常用写法（"存入人民币"），
     * 与「入账」不同词，漏了会导致收入被判成无法识别。
     */
    private val incomeWords = listOf(
        "收款", "收到", "入账", "到账", "红包", "退款", "退回", "存入", "转入"
    )

    /**
     * 支出方向词。
     *
     * 「支出」是银行动账提醒的标准写法（实测：建行"18时22分支出人民币22.90元"）。
     * 补充「付给」「转给」覆盖转账类表述。
     */
    private val expenseWords = listOf(
        "支付", "付款", "消费", "扣款", "转账", "支出", "扣费", "代扣", "付给", "转给"
    )
    private val paymentWords = incomeWords + expenseWords

    /** 通知正文里可能出现的单号写法，与短信侧保持同一套关键字。 */
    private val refRegex = Regex("""(?:订单号|交易单号|流水号|凭证号|参考号)[:：]?\s*([A-Za-z0-9\-]{6,32})""")

    /**
     * 商户名。
     *
     * 微信「支付消息」卡片的结构是：
     * ```
     * 交易对象    西安美汁鸭
     * 交易账户    建设银行银联储蓄卡[3968]
     * ```
     * 抽出来后直接作为 counterparty，比让用户手填体验好得多。
     */
    private val counterpartyRegex = Regex("""(?:交易对象|收款方|商户名?称)[:：]?\s*([^\n]{1,24})""")

    /**
     * 解析结果，带「为什么没解析出来」的原因。
     *
     * 保留原因不是为了给用户看错误，而是为了诊断页能区分：
     * 「文案里有支付词但没金额」（很可能是官方改版）
     * 与「压根不是支付通知」（正常丢弃，不用管）。
     */
    sealed interface Outcome {
        data class Parsed(val captured: Captured) : Outcome

        /** 正文里没有支付类关键词，属于正常忽略，不值得留存。 */
        data object NotPayment : Outcome

        /** 有支付词但抽不出金额——官方改文案的典型症状。 */
        data object NoAmount : Outcome

        /**
         * 有金额但判断不出收支方向。
         *
         * **当前不可达**：paymentWords 就是 incomeWords + expenseWords，
         * 能走到这里说明已命中支付词，而支付词必然带方向。
         * 保留它是为将来把「支付词」与「方向词」拆开时留兜底。
         */
        data object NoDirection : Outcome
    }

    /**
     * 是否为值得进一步解析的「疑似银行动账通知」。
     *
     * 背景：白名单只覆盖微信/支付宝/云闪付，但国内银行 App 有几十家，
     * 包名无法穷举（建行的「动账提醒」就是白名单外的典型例子）。
     * 每加一家银行就改代码发版不可持续，所以改成「排除法」：
     * 排掉明显不可能发动账通知的系统类应用，其余交给解析器判断。
     *
     * 真正的判别仍是 [parseDetailed] 的金额与方向校验 ——
     * 抽不出金额的通知会被判为 NotPayment 并记录到诊断页，不会误入账。
     */
    fun looksLikeBankNotice(packageName: String): Boolean {
        // 系统界面、设置、桌面、输入法这类包名不会发动账通知，排除以减少无谓解析。
        // 注意：不排除 com.google.android.* 之外的第三方应用 ——
        // 银行 App 的包名五花八门（com.chinamworld.* 等），只能靠后续校验兜底。
        // 短信应用必须排除。
        //
        // 这是一个实测踩到的坑：短信进来后会在通知栏留一条通知，
        // 如果放行短信应用的包名，同一条短信会被「短信通道」和「通知通道」各收一次；
        // 更糟的是短信通道会做发送号白名单校验（陌生号码拒绝），
        // 而通知通道没有这层校验 —— 结果就是本该被拒绝的陌生号码短信从通知通道漏进来。
        val excluded = listOf(
            "com.android.systemui",
            "com.android.settings",
            "com.android.launcher",
            "com.android.shell",
            "com.black2716.paysnap",
            // 各家 ROM 的短信应用
            "com.android.mms",
            "com.android.messaging",
            "com.google.android.apps.messaging",
            "com.samsung.android.messaging",
            "com.oneplus.mms",
            "com.coloros.mms",
            "com.heytap.mms",
            "com.xiaomi.mms",
            "com.miui.mms"
        )
        // 前缀用 "==" 或 "点号分隔的子包" 两种形式匹配，
        // 同时兼容 launcher / launcher3 这类**后缀拼接**的变体 ——
        // 只判断 startsWith("$it.") 会漏掉 com.android.launcher3。
        return excluded.none { base ->
            packageName == base ||
                packageName.startsWith("$base.") ||
                packageName.startsWith(base)
        }
    }

    fun parse(packageName: String, title: String, content: String): Captured? =
        (parseDetailed(packageName, title, content) as? Outcome.Parsed)?.captured

    fun parseDetailed(packageName: String, title: String, content: String): Outcome {
        val combined = listOf(title, content)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()
        if (combined.length < 3) return Outcome.NotPayment
        if (paymentWords.none { combined.contains(it) }) return Outcome.NotPayment

        val raw = symbolRegex.find(combined)?.groupValues?.get(1)
            ?: yuanRegex.find(combined)?.groupValues?.get(1)
            ?: return Outcome.NoAmount
        val cents = runCatching {
            BigDecimal(raw.replace(",", "")).movePointRight(2)
                .setScale(0, RoundingMode.HALF_UP).toLong()
        }.getOrNull() ?: return Outcome.NoAmount
        if (cents <= 0) return Outcome.NoAmount

        val kind = when {
            incomeWords.any { combined.contains(it) } -> TxnKind.INCOME
            expenseWords.any { combined.contains(it) } -> TxnKind.EXPENSE
            else -> return Outcome.NoDirection
        }

        val refNo = refRegex.find(combined)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
        val counterparty = counterpartyRegex.find(combined)?.groupValues?.getOrNull(1)
            ?.trim()
            ?.takeIf { it.isNotEmpty() && it.length <= 24 }
            .orEmpty()

        return Outcome.Parsed(Captured(cents, kind, combined.take(120), refNo, counterparty))
    }
}

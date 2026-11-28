/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: TxnCsv.kt
 * 说明: 流水导出为 CSV
 */

package com.black2716.paysnap.export

import com.black2716.paysnap.data.Txn
import com.black2716.paysnap.data.TxnKind
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 把流水写成 CSV。
 *
 * 两条硬约束：
 *
 * 1. **表头必须能被 [com.black2716.paysnap.importer.GenericBillParser] 再读回来**。
 *    那个解析器用「别名 + 前缀匹配」认列，所以这里用的每个表头都得命中它的别名表：
 *    「日期时间」命中 timeAliases、「收支类型」命中 typeAliases、「金额」命中 amountAliases、
 *    「分类」命中 categoryAliases、「账户名称」命中 accountAliases、「备注」命中 noteAliases、
 *    「对方」命中 counterpartyAliases。改这里的表头名，导出的文件就无法自导入。
 *
 * 2. **金额写纯数字，不写千分位**。导出文件是给 Excel 和别的记账 App 读的，
 *    `1,234.00` 会让按逗号分列的解析器多半列出一列；用引号包住虽然技术上合法，
 *    但用 Excel 打开后那一列会变成文本而不是数字。
 */
object TxnCsv {

    /**
     * 表头顺序即列顺序。
     *
     * 第一列是时间、第三列是金额：GenericBillParser.findHeader 要求表头里同时存在
     * 时间列与金额列，这里前两列就是它们，即使别的工具只读前几列也能认出来。
     */
    val HEADER: List<String> = listOf(
        "日期时间",
        "收支类型",
        "金额",
        "分类",
        "账户名称",
        "备注",
        "对方"
    )

    private val timeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    private val zone: ZoneId = ZoneId.systemDefault()

    /** 收支方向的中文名。转账也写出来 —— 导出是给人看的账，缺行比多一行更难查。 */
    fun kindLabel(kind: TxnKind): String = when (kind) {
        TxnKind.EXPENSE -> "支出"
        TxnKind.INCOME -> "收入"
        TxnKind.TRANSFER -> "转账"
    }

    /** 时间统一成 `yyyy-MM-dd HH:mm:ss`，这正是 BillValues.parseTime 认的格式之一。 */
    fun timeLabel(millis: Long): String =
        timeFormatter.format(Instant.ofEpochMilli(millis).atZone(zone))

    /**
     * 金额：分转成两位小数的纯数字。
     *
     * 不用 [com.black2716.paysnap.util.Money.format] —— 那个带千分位逗号。
     */
    fun amountLabel(cents: Long): String =
        BigDecimal.valueOf(cents, 2).toPlainString()

    /** 一行数据。转账把对方账户写进「对方」列，否则那笔钱的去向在文件里看不出来。 */
    fun row(
        txn: Txn,
        categoryName: String?,
        accountName: String?,
        toAccountName: String? = null
    ): List<String> = listOf(
        timeLabel(txn.time),
        kindLabel(txn.kind),
        amountLabel(txn.amount),
        categoryName.orEmpty(),
        accountName.orEmpty(),
        txn.note,
        if (txn.kind == TxnKind.TRANSFER && !toAccountName.isNullOrBlank()) {
            toAccountName
        } else {
            txn.counterparty
        }
    )

    /**
     * 整份文件的文本（含 UTF-8 BOM）。
     *
     * BOM 是给 Excel 的：不加的话 Windows 版 Excel 双击打开中文表头是乱码，
     * 用户会以为导出的文件坏了。[com.black2716.paysnap.importer.CsvParser] 会去掉 BOM，
     * 自己再导入不受影响。
     */
    fun build(
        txns: List<Txn>,
        categoryName: (Long?) -> String?,
        accountName: (Long?) -> String?
    ): String = buildString {
        append('\uFEFF')
        appendLine(HEADER.joinToString(",") { escape(it) })
        txns.forEach { txn ->
            val cells = row(
                txn = txn,
                categoryName = categoryName(txn.categoryId),
                accountName = accountName(txn.accountId),
                toAccountName = accountName(txn.toAccountId)
            )
            appendLine(cells.joinToString(",") { escape(it) })
        }
    }

    /**
     * 单元格转义。
     *
     * 规则与 [com.black2716.paysnap.importer.CsvParser] 的读取侧一一对应：
     * 含逗号 / 双引号 / 换行 / 回车时整体加双引号，内部的引号翻倍。
     * 前后空格不触发加引号 —— 读取侧不 trim，加了引号反而会让空格变成内容。
     */
    fun escape(value: String): String {
        val needsQuote = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        if (!needsQuote) return value
        return "\"" + value.replace("\"", "\"\"") + "\""
    }
}

/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-10-31
 * 协议: Apache License 2.0
 *
 * 文件: BillModels.kt
 * 说明: 账单导入数据模型
 */

package com.black2716.paysnap.importer

import com.black2716.paysnap.data.TxnKind

data class BillRow(
    val time: Long,
    val amountCents: Long,
    val kind: TxnKind,
    val counterparty: String,
    val note: String,
    val typeText: String,
    val externalId: String,
    val categoryName: String? = null,
    val accountName: String? = null
)

data class ParsedBill(
    val rows: List<BillRow>,
    val skipped: Int,
    val sourceLabel: String,
    val containsAccounts: Boolean = false
) {
    val expenseTotal: Long get() = rows.filter { it.kind == TxnKind.EXPENSE }.sumOf { it.amountCents }
    val incomeTotal: Long get() = rows.filter { it.kind == TxnKind.INCOME }.sumOf { it.amountCents }
}

data class ImportCommit(val imported: Int, val duplicates: Int)

class BillImportException(message: String) : Exception(message)

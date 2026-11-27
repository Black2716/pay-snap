/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-10-31
 * 协议: Apache License 2.0
 *
 * 文件: TxnUiMapper.kt
 * 说明: 流水实体到界面模型的统一映射
 */

package com.black2716.paysnap.ui

import com.black2716.paysnap.data.Account
import com.black2716.paysnap.data.Category
import com.black2716.paysnap.data.Txn
import com.black2716.paysnap.data.TxnKind

/**
 * 把 [Txn] 列表映射为界面模型列表。
 *
 * 原先 `txns`（当月流水）与 `pending`（待确认流水）各写了一份逐字相同的
 * 三段 map/associateBy 逻辑；这里提成一个函数，两条数据流共用，
 * 保证"分类/账户/转入账户"的解析规则只存在一处。
 */
fun List<Txn>.toTxnUi(
    categories: List<Category>,
    accounts: List<AccountUi>
): List<TxnUi> {
    if (isEmpty()) return emptyList()
    val categoryById = categories.associateBy { it.id }
    val accountById = accounts.associateBy { it.account.id }
    return map { txn ->
        TxnUi(
            txn = txn,
            category = txn.categoryId?.let(categoryById::get),
            account = accountById[txn.accountId]?.account,
            toAccount = txn.toAccountId?.let(accountById::get)?.account
        )
    }
}

/** 按收支类型汇总金额（分）。单次遍历，避免 filter + sumOf 的两次扫描。 */
fun List<TxnUi>.sumAmountOf(kind: TxnKind): Long {
    var total = 0L
    for (item in this) {
        if (item.txn.kind == kind) total += item.txn.amount
    }
    return total
}

/** 账户名解析辅助：取第一个匹配类型的账户（导入时用于别名映射）。 */
internal fun List<Account>.firstOfType(type: String): Account? =
    firstOrNull { it.type.name == type }

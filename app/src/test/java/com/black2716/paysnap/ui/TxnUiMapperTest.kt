/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: TxnUiMapperTest.kt
 * 说明: 流水展示模型映射的单元测试
 */

package com.black2716.paysnap.ui

import com.black2716.paysnap.data.Account
import com.black2716.paysnap.data.AccountType
import com.black2716.paysnap.data.Category
import com.black2716.paysnap.data.Txn
import com.black2716.paysnap.data.TxnKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * TxnUiMapper 取代了原先 `txns` 与 `pending` 两处逐字重复的组装逻辑，
 * 这里锁住"分类/账户/转入账户三处解析"与"按类型求和"的行为。
 */
class TxnUiMapperTest {

    private val alipay = Account(id = 1, name = "支付宝", type = AccountType.ALIPAY)
    private val bank = Account(id = 2, name = "银行卡", type = AccountType.BANK)
    private val food = Category(id = 10, name = "餐饮", iconKey = "restaurant", colorIndex = 0, kind = TxnKind.EXPENSE)

    @Test
    fun `maps category account and transfer target`() {
        val txn = Txn(
            bookId = 1,
            accountId = 1,
            toAccountId = 2,
            categoryId = 10,
            kind = TxnKind.TRANSFER,
            amount = 500,
            time = 0
        )

        val ui = listOf(txn).toTxnUi(
            categories = listOf(food),
            accounts = listOf(AccountUi(alipay, 0), AccountUi(bank, 0))
        ).single()

        assertSame(txn, ui.txn)
        assertEquals("餐饮", ui.category?.name)
        assertEquals("支付宝", ui.account?.name)
        assertEquals("银行卡", ui.toAccount?.name)
    }

    @Test
    fun `missing references resolve to null instead of throwing`() {
        val txn = Txn(
            bookId = 1,
            accountId = 99,
            categoryId = 42,
            kind = TxnKind.EXPENSE,
            amount = 100,
            time = 0
        )

        val ui = listOf(txn).toTxnUi(emptyList(), emptyList()).single()

        assertNull(ui.category)
        assertNull(ui.account)
        assertNull(ui.toAccount)
    }

    @Test
    fun `empty input returns empty list`() {
        assertEquals(emptyList<TxnUi>(), emptyList<Txn>().toTxnUi(listOf(food), emptyList()))
    }

    @Test
    fun `sum amount of ignores other kinds`() {
        val items = listOf(
            Txn(bookId = 1, accountId = 1, kind = TxnKind.EXPENSE, amount = 300, time = 0),
            Txn(bookId = 1, accountId = 1, kind = TxnKind.EXPENSE, amount = 700, time = 0),
            Txn(bookId = 1, accountId = 1, kind = TxnKind.INCOME, amount = 5_000, time = 0),
            Txn(bookId = 1, accountId = 1, kind = TxnKind.TRANSFER, amount = 9_999, time = 0)
        ).toTxnUi(emptyList(), emptyList())

        assertEquals(1_000L, items.sumAmountOf(TxnKind.EXPENSE))
        assertEquals(5_000L, items.sumAmountOf(TxnKind.INCOME))
        // sumAmountOf 是"按类型求和"的通用工具，不负责过滤转账；
        // 转账不进统计是调用方（MonthSummary / ChartBuilder）的职责，这里如实返回该类型合计。
        assertEquals(9_999L, items.sumAmountOf(TxnKind.TRANSFER))
    }
}

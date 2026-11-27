/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: ChartBuilderTest.kt
 * 说明: 图表与月度汇总聚合的单元测试
 */

package com.black2716.paysnap.ui

import com.black2716.paysnap.data.Category
import com.black2716.paysnap.data.Txn
import com.black2716.paysnap.data.TxnKind
import com.black2716.paysnap.util.Dates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

/**
 * ChartBuilder 是纯计算，不碰 Android 框架，因此在 JVM 上直接跑。
 *
 * 这里覆盖三条最容易算错、且原先完全没有测试的规则：
 * 转账不计入收支、未分类流水用固定下标上色、近六月按半开区间分桶。
 */
class ChartBuilderTest {

    private fun txn(
        kind: TxnKind,
        amount: Long,
        time: Long,
        categoryId: Long? = null
    ) = Txn(
        bookId = 1,
        accountId = 1,
        categoryId = categoryId,
        kind = kind,
        amount = amount,
        time = time
    )

    private fun ui(txn: Txn, category: Category? = null) = TxnUi(
        txn = txn,
        category = category,
        account = null,
        toAccount = null
    )

    @Test
    fun `transfer is excluded from chart totals`() {
        val data = ChartBuilder.buildChart(
            listOf(
                ui(txn(TxnKind.EXPENSE, 1_000, 0)),
                ui(txn(TxnKind.INCOME, 5_000, 0)),
                ui(txn(TxnKind.TRANSFER, 9_999, 0))
            )
        )
        assertEquals(1_000L, data.expenseTotal)
        assertEquals(5_000L, data.incomeTotal)
        assertEquals(1, data.expense.size)
        assertEquals(1, data.income.size)
    }

    @Test
    fun `uncategorized expense uses the fixed fallback color index`() {
        val data = ChartBuilder.buildChart(listOf(ui(txn(TxnKind.EXPENSE, 300, 0))))
        val slice = data.expense.single()
        assertEquals(null, slice.category)
        assertEquals(ChartBuilder.UNCATEGORIZED_COLOR_INDEX, slice.colorIndex)
        assertEquals(1f, slice.fraction)
    }

    @Test
    fun `slices group by category and sort by amount desc`() {
        val food = Category(id = 7, name = "餐饮", iconKey = "restaurant", colorIndex = 0, kind = TxnKind.EXPENSE)
        val bus = Category(id = 8, name = "交通", iconKey = "bus", colorIndex = 2, kind = TxnKind.EXPENSE)
        val data = ChartBuilder.buildChart(
            listOf(
                ui(txn(TxnKind.EXPENSE, 200, 0, categoryId = 8), bus),
                ui(txn(TxnKind.EXPENSE, 800, 0, categoryId = 7), food),
                ui(txn(TxnKind.EXPENSE, 200, 0, categoryId = 7), food)
            )
        )
        assertEquals(1_200L, data.expenseTotal)
        assertEquals(2, data.expense.size)
        assertEquals("餐饮", data.expense[0].category?.name)
        assertEquals(1_000L, data.expense[0].amount)
        assertEquals(0, data.expense[0].colorIndex)
        assertEquals("交通", data.expense[1].category?.name)
        assertEquals(200L, data.expense[1].amount)
        assertTrue(data.expense[0].fraction > data.expense[1].fraction)
    }

    @Test
    fun `six month bars bucket by half open interval and stay six long`() {
        val end = YearMonth.of(2026, 10)
        val inCurrent = Dates.monthStart(end) + 1
        val inPrevious = Dates.monthStart(end.minusMonths(1)) + 1
        val outOfRange = Dates.monthStart(end.minusMonths(7))

        val bars = ChartBuilder.buildMonths(
            listOf(
                txn(TxnKind.EXPENSE, 100, inCurrent),
                txn(TxnKind.INCOME, 900, inCurrent),
                txn(TxnKind.EXPENSE, 50, inPrevious),
                txn(TxnKind.EXPENSE, 999, outOfRange)
            ),
            end
        )

        assertEquals(ChartBuilder.MONTH_BAR_COUNT, bars.size)
        assertEquals("10月", bars.last().label)
        assertEquals(100L, bars.last().expense)
        assertEquals(900L, bars.last().income)
        assertEquals(50L, bars[4].expense)
        // 六个月之外的那笔不能落到任何一根柱子上
        assertEquals(150L, bars.sumOf { it.expense })
    }

    @Test
    fun `empty month list still returns six zero bars`() {
        val bars = ChartBuilder.buildMonths(emptyList(), YearMonth.of(2026, 1))
        assertEquals(6, bars.size)
        assertEquals(0L, bars.sumOf { it.expense })
        assertEquals("1月", bars.last().label)
    }
}

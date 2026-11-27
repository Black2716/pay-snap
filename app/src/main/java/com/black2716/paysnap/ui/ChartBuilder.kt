/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-10-31
 * 协议: Apache License 2.0
 *
 * 文件: ChartBuilder.kt
 * 说明: 图表数据聚合（单次遍历）
 */

package com.black2716.paysnap.ui

import com.black2716.paysnap.data.Category
import com.black2716.paysnap.data.Txn
import com.black2716.paysnap.data.TxnKind
import com.black2716.paysnap.util.Dates
import java.time.YearMonth

/**
 * 图表聚合常量与算法。
 *
 * 从 AppViewModel 里搬出来的纯函数，不依赖 Android 框架，可以直接单元测试。
 */
object ChartBuilder {

    /**
     * 未分类流水使用的调色板下标。
     *
     * 原实现直接在 `category?.colorIndex ?: 14` 里写死 14，看起来像魔法数。
     * 实际含义是"未分类用第 15 个色板颜色（灰）"，这里命名后语义自解释。
     *
     * 该值与 [com.black2716.paysnap.ui.theme.CATEGORY_COLOR_COUNT] 联动：
     * 调色盘增删颜色后这里也要跟着调整，否则未分类会串色。
     */
    const val UNCATEGORIZED_COLOR_INDEX: Int = 14

    /** 六个月柱状图覆盖的月份数量。 */
    const val MONTH_BAR_COUNT: Int = 6

    /**
     * 按分类聚合当月收支。
     *
     * 一次遍历同时算出总额与各分类金额，替代原来"先 filter 求 total、再 groupBy 求和"的两次扫描。
     */
    fun buildChart(list: List<TxnUi>): ChartData {
        val expense = LinkedHashMap<Long?, Long>()
        var expenseTotal = 0L
        val income = LinkedHashMap<Long?, Long>()
        var incomeTotal = 0L
        val categoryById = HashMap<Long?, Category?>()

        for (item in list) {
            val txn = item.txn
            when (txn.kind) {
                TxnKind.EXPENSE -> {
                    expense[txn.categoryId] = (expense[txn.categoryId] ?: 0L) + txn.amount
                    expenseTotal += txn.amount
                    categoryById.putIfAbsent(txn.categoryId, item.category)
                }

                TxnKind.INCOME -> {
                    income[txn.categoryId] = (income[txn.categoryId] ?: 0L) + txn.amount
                    incomeTotal += txn.amount
                    categoryById.putIfAbsent(txn.categoryId, item.category)
                }

                TxnKind.TRANSFER -> Unit
            }
        }

        return ChartData(
            expenseTotal = expenseTotal,
            incomeTotal = incomeTotal,
            expense = slices(expense, expenseTotal, categoryById),
            income = slices(income, incomeTotal, categoryById)
        )
    }

    private fun slices(
        amounts: Map<Long?, Long>,
        total: Long,
        categoryById: Map<Long?, Category?>
    ): List<CategorySlice> = amounts.entries
        .map { (categoryId, amount) ->
            val category = categoryById[categoryId]
            CategorySlice(
                category = category,
                amount = amount,
                fraction = if (total > 0) amount.toFloat() / total else 0f,
                colorIndex = category?.colorIndex ?: UNCATEGORIZED_COLOR_INDEX
            )
        }
        .sortedByDescending { it.amount }

    /**
     * 近六个月收支柱状图。
     *
     * 原来每个月都 filter 两遍原始列表（O(月数 × 行数)）；改为一次分组到月份桶。
     * 桶的判定沿用原来的半开区间 [monthStart, monthEndExclusive)。
     */
    fun buildMonths(list: List<Txn>, end: YearMonth): List<MonthBar> {
        val expense = LongArray(MONTH_BAR_COUNT)
        val income = LongArray(MONTH_BAR_COUNT)
        val starts = LongArray(MONTH_BAR_COUNT)
        val ends = LongArray(MONTH_BAR_COUNT)
        val months = ArrayList<YearMonth>(MONTH_BAR_COUNT)

        for (offset in (MONTH_BAR_COUNT - 1) downTo 0) {
            val index = MONTH_BAR_COUNT - 1 - offset
            val ym = end.minusMonths(offset.toLong())
            months += ym
            starts[index] = Dates.monthStart(ym)
            ends[index] = Dates.monthEndExclusive(ym)
        }

        for (txn in list) {
            for (index in 0 until MONTH_BAR_COUNT) {
                if (txn.time >= starts[index] && txn.time < ends[index]) {
                    when (txn.kind) {
                        TxnKind.EXPENSE -> expense[index] += txn.amount
                        TxnKind.INCOME -> income[index] += txn.amount
                        TxnKind.TRANSFER -> Unit
                    }
                    break
                }
            }
        }

        return months.mapIndexed { index, ym ->
            MonthBar(
                label = "${ym.monthValue}月",
                expense = expense[index],
                income = income[index]
            )
        }
    }
}

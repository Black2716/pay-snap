/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: SearchState.kt
 * 说明: 流水搜索的条件与时间范围
 */

package com.black2716.paysnap.ui

import com.black2716.paysnap.data.TxnKind
import com.black2716.paysnap.util.Dates
import java.time.YearMonth

/**
 * 搜索的时间范围档位。
 *
 * 只给三档 + 全部，不做自定义起止日期：记账 App 里「翻某一段时间的账」
 * 九成是这三种意图（这月 / 近三月 / 今年），再细的用日历或导出查更顺手。
 */
enum class SearchRange(val label: String) {
    MONTH("本月"),
    QUARTER("近三月"),
    YEAR("今年"),
    ALL("全部");

    /**
     * 左闭右开的时间区间（毫秒）。
     *
     * 上界必须用「下个月的 1 日 0 点」而不是本月最后一天的 23:59:59.999 ——
     * 后者会漏掉恰好落在最后一毫秒的流水，而 [Dates.monthEndExclusive] 已经算好了。
     */
    fun bounds(now: YearMonth = YearMonth.now()): Pair<Long, Long> = when (this) {
        MONTH -> Dates.monthStart(now) to Dates.monthEndExclusive(now)
        QUARTER -> Dates.monthStart(now.minusMonths(2)) to Dates.monthEndExclusive(now)
        YEAR -> Dates.monthStart(YearMonth.of(now.year, 1)) to
            Dates.monthEndExclusive(YearMonth.of(now.year, 12))
        // 全量：左界给 0，右界给 Long.MAX_VALUE。用 0 而不是负数，
        // 因为 Dates.monthStart 的结果恒为正，两者在同一条 SQL 的 >= / < 里自洽。
        ALL -> 0L to Long.MAX_VALUE
    }
}

/**
 * 一次搜索的条件。
 *
 * 全部可空 / 空串的组合由 [com.black2716.paysnap.data.AppRepository.search] 翻译成
 * 一条带 `:x IS NULL OR ...` 的 SQL，所以这里不需要为条件组合穷举分支。
 */
data class SearchQuery(
    val keyword: String = "",
    val kind: TxnKind? = null,
    val range: SearchRange = SearchRange.MONTH,
    val accountId: Long? = null,
    val categoryId: Long? = null
) {
    /** 是否等于「什么都没筛」。用于决定显示「没有结果」而不是一片空白。 */
    val isEmptyFilter: Boolean
        get() = keyword.isBlank() && kind == null && accountId == null && categoryId == null
}

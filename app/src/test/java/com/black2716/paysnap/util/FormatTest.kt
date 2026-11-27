/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: FormatTest.kt
 * 说明: 金额与日期格式化的单元测试
 */

package com.black2716.paysnap.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/**
 * Money / Dates 是每个屏幕都会用到的底层工具，出错会直接体现为"金额差 100 倍"
 * 或"日期差一天"。原先没有任何测试。
 */
class FormatTest {

    @Test
    fun `cents format to two decimals`() {
        assertEquals("12.50", Money.format(1_250))
        assertEquals("0.00", Money.format(0))
        assertEquals("100.00", Money.format(10_000))
        assertEquals("-12.50", Money.format(-1_250))
    }

    @Test
    fun `input string converts to cents with half up rounding`() {
        assertEquals(1_250L, Money.inputToCents("12.5"))
        assertEquals(1_250L, Money.inputToCents("12.50"))
        assertEquals(1_235L, Money.inputToCents("12.345"))
        assertEquals(100L, Money.inputToCents("1"))
        assertEquals(0L, Money.inputToCents(""))
        assertEquals(0L, Money.inputToCents("abc"))
    }

    @Test
    fun `cents to input drops trailing zeros and hides zero`() {
        assertEquals("12.5", Money.centsToInput(1_250))
        assertEquals("12", Money.centsToInput(1_200))
        assertEquals("", Money.centsToInput(0))
    }

    @Test
    fun `month label and start end are consistent`() {
        val month = java.time.YearMonth.of(2026, 3)
        assertEquals("2026年3月", Dates.monthLabel(month))
        assertEquals(Dates.monthStart(month.plusMonths(1)), Dates.monthEndExclusive(month))
    }

    @Test
    fun `relative date label uses today yesterday and fallback`() {
        val today = LocalDate.now(Dates.zone)
        assertEquals("今天", Dates.relativeDateLabel(Dates.fromLocalDate(today, today.atStartOfDay())))
        assertEquals(
            "昨天",
            Dates.relativeDateLabel(Dates.fromLocalDate(today.minusDays(1), today.atStartOfDay()))
        )
        val old = today.minusDays(10)
        assertEquals(
            "${old.monthValue}月${old.dayOfMonth}日",
            Dates.relativeDateLabel(Dates.fromLocalDate(old, today.atStartOfDay()))
        )
    }

    @Test
    fun `day label carries weekday`() {
        // 2026-11-26 是星期四
        assertEquals("11月26日 周四", Dates.dayLabel(LocalDate.of(2026, 11, 26)))
    }
}

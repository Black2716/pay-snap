/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeReminderTest.kt
 * 说明: 提醒判定的单测
 */

package com.black2716.paysnap.life

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LifeReminderTest {

    private fun day(y: Int, m: Int, d: Int): Long = LocalDate.of(y, m, d).toEpochDay()

    private val today = day(2026, 11, 28)

    private fun candidate(
        id: Long = 1,
        due: Long,
        done: Boolean = false,
        yearly: Boolean = false,
        name: String = "待办",
        title: String = "交房租"
    ) = LifeReminder.Candidate(id, name, title, due, done, yearly)

    @Test
    fun `expired record is not reminded`() {
        val hits = LifeReminder.scan(listOf(candidate(due = day(2026, 11, 20))), today)
        assertEquals(0, hits.size)
    }

    @Test
    fun `due today is reminded`() {
        val hits = LifeReminder.scan(listOf(candidate(due = today)), today)
        assertEquals(1, hits.size)
        assertEquals(0, hits[0].daysLeft)
        assertTrue(hits[0].text.contains("就是今天"))
    }

    @Test
    fun `due tomorrow is reminded`() {
        val hits = LifeReminder.scan(listOf(candidate(due = today + 1)), today)
        assertEquals(1, hits.size)
        assertEquals(1, hits[0].daysLeft)
        assertTrue(hits[0].text.contains("就是明天"))
    }

    @Test
    fun `three days away is too early`() {
        val hits = LifeReminder.scan(listOf(candidate(due = today + 3)), today)
        assertEquals(0, hits.size)
    }

    @Test
    fun `done record is skipped`() {
        val hits = LifeReminder.scan(listOf(candidate(due = today, done = true)), today)
        assertEquals(0, hits.size)
    }

    @Test
    fun `yearly date uses this year not birth year`() {
        // 2000-11-29 生的人，2026-11-28 应该看到「就是明天」
        val hits = LifeReminder.scan(
            listOf(candidate(due = day(2000, 11, 29), yearly = true, name = "生日")),
            today
        )
        assertEquals(1, hits.size)
        assertEquals(1, hits[0].daysLeft)
    }

    @Test
    fun `yearly date already passed this year rolls to next year`() {
        // 生日在 3 月 1 日，11 月 28 日时本年已过，应等到明年 3 月 1 日 —— 今天不该提醒
        val hits = LifeReminder.scan(
            listOf(candidate(due = day(1990, 3, 1), yearly = true, name = "生日")),
            today
        )
        assertEquals(0, hits.size)
    }

    @Test
    fun `feb 29 birthday falls back to feb 28 in common year`() {
        val n = LifeReminder.nextOccurrence(day(2000, 2, 29), day(2027, 1, 1), yearly = true)
        assertEquals(day(2027, 2, 28), n)
    }

    @Test
    fun `sorted by days left then id`() {
        val hits = LifeReminder.scan(
            listOf(
                candidate(id = 5, due = today + 1),
                candidate(id = 2, due = today),
                candidate(id = 9, due = today)
            ),
            today
        )
        assertEquals(listOf(2L, 9L, 5L), hits.map { it.recordId })
    }

    @Test
    fun `negative lead days yields nothing`() {
        val hits = LifeReminder.scan(listOf(candidate(due = today)), today, leadDays = -1)
        assertEquals(0, hits.size)
    }

    @Test
    fun `buildText includes template and title`() {
        assertEquals("生日 · 妈妈 · 就是明天", LifeReminder.buildText("生日", "妈妈", 1))
        assertEquals("妈妈 · 就是明天", LifeReminder.buildText("", "妈妈", 1))
        assertEquals("待办 · 交房租 · 还有 2 天", LifeReminder.buildText("待办", "交房租", 2))
    }

    @Test
    fun `isYearly recognises birthday and anniversary`() {
        assertTrue(LifeReminder.isYearly("生日"))
        assertTrue(LifeReminder.isYearly(" 纪念日 "))
        assertFalse(LifeReminder.isYearly("倒计时"))
        assertFalse(LifeReminder.isYearly("待办"))
    }

    @Test
    fun `non yearly date is used verbatim`() {
        val n = LifeReminder.nextOccurrence(day(2020, 5, 1), today, yearly = false)
        assertEquals(day(2020, 5, 1), n)
    }
}

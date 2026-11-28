/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeReminder.kt
 * 说明: 到点提醒的判定（纯函数，不碰 Android 框架）
 */

package com.black2716.paysnap.life

import java.time.LocalDate

/**
 * 「今天该提醒哪些记录」的判定。
 *
 * 抽成纯函数的原因和 LifeTemplateSync 一样：闹钟和通知是没法在单测里跑的
 * —— 要么上真机、要么 mock 一大圈系统服务。而判断逻辑本身（哪天算到期、
 * 生日怎么跨年、完成的不该吵）才是真的会写错的部分，把它剥出来就能用
 * 普通 JUnit 钉死，时钟也不用假装。
 *
 * 只提醒「今天」和「明天」：
 * - 提前太多天等于噪音，用户会直接把提醒关掉；
 * - 到期当天才提醒，补救已经来不及（生日当天买礼物必然赶不上）。
 *   一天前是唯一同时满足两个需求的时间点。
 */
object LifeReminder {

    /** 提前提醒的天数。0 = 当天，1 = 前一天。 */
    const val LEAD_DAYS = 1

    /**
     * 一条记录的提醒相关事实。
     *
     * @param dueEpochDay 到期日（epochDay）。生日这类存的是「出生那天」，
     *   真正要提醒的是每年的同一天，由 [yearly] 区分。
     * @param yearly 每年重复（生日、纪念日）。
     */
    data class Candidate(
        val recordId: Long,
        val templateName: String,
        val title: String,
        val dueEpochDay: Long,
        val done: Boolean = false,
        val yearly: Boolean = false
    )

    /** 命中：这一条今天要提醒。 */
    data class Hit(
        val recordId: Long,
        val templateName: String,
        val title: String,
        /** 还剩几天：0 = 今天，1 = 明天。 */
        val daysLeft: Int,
        /** 通知正文，已经拼好。 */
        val text: String
    )

    /**
     * 每年重复的日期换算成「下一次发生」的那天。
     *
     * 2 月 29 日出生的人：平年没有 2 月 29，withYear 会抛异常，
     * 这里退到 2 月 28 日 —— 提前一天提醒总比整年不提醒好。
     */
    fun nextOccurrence(dueEpochDay: Long, todayEpochDay: Long, yearly: Boolean): Long {
        if (!yearly) return dueEpochDay
        val due = LocalDate.ofEpochDay(dueEpochDay)
        val today = LocalDate.ofEpochDay(todayEpochDay)
        val thisYear = runCatching { due.withYear(today.year) }
            .getOrElse { due.withYear(today.year).withDayOfMonth(28) }
        if (thisYear.toEpochDay() >= todayEpochDay) return thisYear.toEpochDay()
        return runCatching { due.withYear(today.year + 1) }
            .getOrElse { due.withYear(today.year + 1).withDayOfMonth(28) }
            .toEpochDay()
    }

    /**
     * 今天要提醒哪些。
     *
     * @return 按剩余天数升序（今天到期的排前面），同一天按记录 id 稳定排序。
     */
    fun scan(
        candidates: List<Candidate>,
        todayEpochDay: Long,
        leadDays: Int = LEAD_DAYS
    ): List<Hit> {
        if (leadDays < 0) return emptyList()
        return candidates
            .asSequence()
            .filter { !it.done }
            .mapNotNull { c ->
                val due = nextOccurrence(c.dueEpochDay, todayEpochDay, c.yearly)
                val daysLeft = (due - todayEpochDay).toInt()
                if (daysLeft < 0 || daysLeft > leadDays) return@mapNotNull null
                Hit(
                    recordId = c.recordId,
                    templateName = c.templateName,
                    title = c.title,
                    daysLeft = daysLeft,
                    text = buildText(c.templateName, c.title, daysLeft)
                )
            }
            .sortedWith(compareBy({ it.daysLeft }, { it.recordId }))
            .toList()
    }

    /**
     * 通知正文。
     *
     * 模板名放前面：「生日 · 妈妈 · 就是明天」比「妈妈 · 就是明天」更容易
     * 在通知栏那一行里被认出来是什么事。
     */
    fun buildText(templateName: String, title: String, daysLeft: Int): String {
        val head = if (templateName.isBlank()) title else templateName + " · " + title
        val whenPart = when (daysLeft) {
            0 -> "就是今天"
            1 -> "就是明天"
            else -> "还有 " + daysLeft + " 天"
        }
        return head + " · " + whenPart
    }

    /**
     * 这条记录的日期要不要按每年重复处理。
     *
     * 判断依据只有模板名 —— 数据库里没有「重复规则」这个字段，为了一个布尔值
     * 加列、加迁移、改所有历史模板不值得。生日与纪念日的名字几乎是固定的，
     * 用户自建的模板只要叫「生日」也会被认出来，符合直觉。
     */
    fun isYearly(templateName: String): Boolean {
        val n = templateName.trim()
        return n.contains("生日") || n.contains("纪念日")
    }
}

/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeDerived.kt
 * 说明: 派生值计算（不入库，展示时算）
 */

package com.black2716.paysnap.life

/**
 * 派生字段计算。
 *
 * 一律**不写库**：派生值完全由原始字段与当前时间决定，
 * 存下来就必然要处理"原始值改了要同步"的问题，而这类同步迟早会漏。
 *
 * 所有函数都对坏输入返回 null（而不是 0）—— 0 会被误当成"真的算出来是零"。
 */
object LifeDerived {

    /** 剩余量：total - part，单位与原始值一致（分的整数）。 */
    fun remaining(part: Long?, total: Long?): Long? {
        if (part == null || total == null) return null
        return (total - part).coerceAtLeast(0L)
    }

    /** 完成百分比 0..100；分母 <= 0 时返回 null。 */
    fun percent(part: Long?, total: Long?): Int? {
        if (part == null || total == null || total <= 0L) return null
        return ((part * 100) / total).coerceIn(0L, 100L).toInt()
    }

    /**
     * 距今天数。
     *
     * @param targetEpochDay 目标日期（epochDay）
     * @param todayEpochDay 今天（epochDay）
     * @return 正数 = 还没到（还剩几天），负数 = 已过，0 = 今天
     */
    fun daysFromToday(targetEpochDay: Long?, todayEpochDay: Long): Int? {
        if (targetEpochDay == null) return null
        return (targetEpochDay - todayEpochDay).toInt()
    }

    /**
     * 连续天数。
     *
     * 输入是一组 epochDay（同一模板下的打卡日），返回"从最近一天往前推"的连续长度。
     * 只要断了就停 —— 中间缺一天即重新计数。
     */
    fun streak(epochDays: List<Long>, todayEpochDay: Long): Int {
        if (epochDays.isEmpty()) return 0
        val days = epochDays.distinct().sortedDescending()
        val latest = days.first()
        // 最近一次打卡既不是今天也不是昨天，连续已经断了
        if (latest != todayEpochDay && latest != todayEpochDay - 1) return 0
        var count = 1
        var expected = latest - 1
        for (d in days.drop(1)) {
            if (d == expected) {
                count++
                expected--
            } else {
                break
            }
        }
        return count
    }
}

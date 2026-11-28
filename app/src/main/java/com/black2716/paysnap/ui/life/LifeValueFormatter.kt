/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeValueFormatter.kt
 * 说明: 字段值的统一格式化
 */

package com.black2716.paysnap.ui.life

import com.black2716.paysnap.life.LifeFieldConfig
import com.black2716.paysnap.life.LifeFieldType
import com.black2716.paysnap.util.Money
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 字段值格式化。
 *
 * 集中一处而不是散在列表/详情/卡片里：否则同一个"金额"在三处可能显示成
 * "1234.00" / "¥1234" / "1234 元"，用户会以为数据不一致。
 */
object LifeValueFormatter {

    private val dateFmt = DateTimeFormatter.ofPattern("M月d日")
    private val yearFmt = DateTimeFormatter.ofPattern("yyyy年M月d日")

    fun format(field: LifeFieldConfig, raw: String): String {
        if (raw.isBlank()) return ""
        return when (field.type) {
            LifeFieldType.MONEY -> raw.toLongOrNull()?.let { Money.format(it) } ?: raw
            LifeFieldType.NUMBER -> raw.toDoubleOrNull()?.let { trimNumber(it) } ?: raw
            LifeFieldType.DATE -> raw.toLongOrNull()?.let { formatDate(it) } ?: raw
            LifeFieldType.TIME -> raw
            LifeFieldType.BOOLEAN -> if (raw == "true") "已完成" else "未完成"
            LifeFieldType.SELECT, LifeFieldType.MULTI_SELECT -> raw
            LifeFieldType.RATING -> "★".repeat(raw.toIntOrNull()?.coerceIn(0, 5) ?: 0)
            LifeFieldType.TEXT -> raw
        }
    }

    fun formatDate(epochMillis: Long): String {
        val zoned = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
        val thisYear = java.time.Year.now().value
        return if (zoned.year == thisYear) dateFmt.format(zoned) else yearFmt.format(zoned)
    }

    /** 去掉 "12.0" 这种多余的小数尾巴，但保留 "12.5"。 */
    private fun trimNumber(v: Double): String =
        if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()
}

/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeBoard.kt
 * 说明: 主页看板的分区构建（今日 / 逾期 / 待安排 / 已完成）
 */

package com.black2716.paysnap.ui.life

import com.black2716.paysnap.data.LifeRecord
import com.black2716.paysnap.data.LifeTemplate
import com.black2716.paysnap.life.LifeDerived
import com.black2716.paysnap.life.LifeFieldCodec
import com.black2716.paysnap.life.LifeFieldConfig
import com.black2716.paysnap.life.LifeFieldRole
import com.black2716.paysnap.life.LifeFieldType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 主页看板的一行。
 *
 * @param cardFields 卡片上要显示的其他字段（已格式化好）
 * @param progress 有进度语义时的 0..1 比例
 */
data class BoardRow(
    val record: LifeRecord,
    val templateId: Long,
    val templateName: String,
    val iconText: String,
    val title: String,
    val subtitle: String?,
    val cardFields: List<Pair<String, String>>,
    val progress: Float?,
    val done: Boolean,
    val dueDate: LocalDate?
)

/**
 * 看板分区。
 *
 * 这是从 PalmNote 主页学到的核心结构：**不按模板罗列，按时间紧迫度分区**。
 * 按模板列（我上一版的做法）用户要挨个点开才知道今天该做什么；
 * 按逾期/今日/待安排分区，打开就直接看到"现在要做什么"。
 */
data class Board(
    val overdue: List<BoardRow> = emptyList(),
    val today: List<BoardRow> = emptyList(),
    val unscheduled: List<BoardRow> = emptyList(),
    val completed: List<BoardRow> = emptyList()
) {
    val hasAny: Boolean get() = overdue.isNotEmpty() || today.isNotEmpty() || unscheduled.isNotEmpty() || completed.isNotEmpty()
}

object LifeBoardBuilder {

    private val zone: ZoneId get() = ZoneId.systemDefault()

    fun build(
        records: List<LifeRecord>,
        templates: List<LifeTemplate>,
        today: LocalDate = LocalDate.now()
    ): Board {
        val tplById = templates.associateBy { it.id }
        val fieldsById = templates.associate { it.id to LifeFieldCodec.decodeFields(it.fieldsConfig) }

        val rows = records.mapNotNull { rec ->
            val tpl = tplById[rec.templateId] ?: return@mapNotNull null
            val fields = fieldsById[rec.templateId].orEmpty()
            toRow(rec, tpl, fields)
        }

        return Board(
            overdue = rows.filter { !it.done && it.dueDate != null && it.dueDate.isBefore(today) }
                .sortedBy { it.dueDate },
            today = rows.filter { !it.done && it.dueDate == today },
            // 没有截止日期的：倒计时/生日这类天然有日期，待办没填日期就会落在这里
            unscheduled = rows.filter { !it.done && it.dueDate == null },
            completed = rows.filter { it.done }
        )
    }

    private fun toRow(
        rec: LifeRecord,
        tpl: LifeTemplate,
        fields: List<LifeFieldConfig>
    ): BoardRow {
        val values = LifeFieldCodec.decodeValues(rec.values)

        fun valueOf(role: LifeFieldRole): Pair<LifeFieldConfig, String>? =
            fields.firstOrNull { it.role == role }?.let { f -> f to (values[f.key].orEmpty()) }

        val titleField = valueOf(LifeFieldRole.TITLE)
        val title = when {
            titleField != null && titleField.second.isNotBlank() ->
                LifeValueFormatter.format(titleField.first, titleField.second)
            else -> tpl.name
        }

        val doneField = valueOf(LifeFieldRole.DONE)
        val done = doneField?.second == "true"

        val dueField = valueOf(LifeFieldRole.DUE)
        val dueDate = dueField?.second?.toLongOrNull()?.let {
            Instant.ofEpochMilli(it).atZone(zone).toLocalDate()
        }

        // 进度：优先用角色，退化到 progressPart/progressTotal 标记
        val targetPair = valueOf(LifeFieldRole.TARGET)
            ?: fields.firstOrNull { it.progressTotal }?.let { it to (values[it.key].orEmpty()) }
        val actualPair = valueOf(LifeFieldRole.ACTUAL)
            ?: fields.firstOrNull { it.progressPart }?.let { it to (values[it.key].orEmpty()) }
        val progress = progressOf(actualPair, targetPair)

        // 副标题：到期日优先，其次金额
        val subtitle = when {
            dueDate != null -> {
                val days = LifeDerived.daysFromToday(dueDate.toEpochDay(), LocalDate.now().toEpochDay())
                when {
                    days == null -> null
                    days == 0 -> "今天到期"
                    days == 1 -> "明天到期"
                    days > 0 -> "还剩 $days 天"
                    else -> "已过期 ${-days} 天"
                }
            }
            else -> null
        }

        val cardFields = fields
            .filter { it.showInCard && it.role == LifeFieldRole.PLAIN && it.type != LifeFieldType.BOOLEAN }
            .mapNotNull { f ->
                val raw = values[f.key].orEmpty()
                val text = LifeValueFormatter.format(f, raw)
                if (text.isBlank()) null else f.label to text
            }

        return BoardRow(
            record = rec,
            templateId = tpl.id,
            templateName = tpl.name,
            iconText = tpl.name.take(1),
            title = title,
            subtitle = subtitle,
            cardFields = cardFields,
            progress = progress,
            done = done,
            dueDate = dueDate
        )
    }

    /**
     * 进度比例。
     *
     * 金额字段存的是「分」（整数），所以这里直接按数值比，不需要再乘除。
     * 目标 <= 0 时返回 null —— 没有目标就谈不上进度。
     */
    private fun progressOf(
        actual: Pair<LifeFieldConfig, String>?,
        target: Pair<LifeFieldConfig, String>?
    ): Float? {
        if (actual == null || target == null) return null
        val a = actual.second.toDoubleOrNull() ?: return null
        val t = target.second.toDoubleOrNull() ?: return null
        if (t <= 0.0) return null
        return (a / t).toFloat().coerceIn(0f, 1f)
    }
}

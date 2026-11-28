/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeCalendarScreen.kt
 * 说明: 生活模块月历视图
 */

package com.black2716.paysnap.ui.life

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.black2716.paysnap.ui.components.EmptyState
import com.black2716.paysnap.ui.components.TopBar
import com.black2716.paysnap.ui.theme.Amber
import com.black2716.paysnap.ui.theme.AmberSoft
import com.black2716.paysnap.ui.theme.Card
import com.black2716.paysnap.ui.theme.Ink
import com.black2716.paysnap.ui.theme.InkFaint
import com.black2716.paysnap.ui.theme.InkSoft
import com.black2716.paysnap.ui.theme.Line
import com.black2716.paysnap.ui.theme.Paper
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * 月历视图。
 *
 * 借鉴 PalmNote 的月历：**格子按当天记录条数着色**（heatLevel），
 * 一眼能看出哪几天密集、哪段空白。它用 5 档热度加分类色点；
 * 这里只保留热度档位 —— 分类色点会让 7×6 的格子变花，本 App 走极简风。
 *
 * 点某一天 → 下方列出当天记录。
 */
@Composable
fun LifeCalendarScreen(
    viewModel: LifeViewModel,
    onOpenRecord: (Long) -> Unit,
    onBack: () -> Unit
) {
    val records by viewModel.records.collectAsStateWithLifecycle()
    val templates by viewModel.templates.collectAsStateWithLifecycle()
    var month by remember { mutableStateOf(YearMonth.now()) }
    var selected by remember { mutableStateOf<LocalDate?>(null) }

    val zone = ZoneId.systemDefault()
    // 按本地日期归组：occurredAt 是毫秒时间戳，必须按用户时区换算，
    // 否则东八区凌晨的记录会被算到前一天。
    val byDate = remember(records) {
        records.groupBy {
            Instant.ofEpochMilli(it.record.occurredAt).atZone(zone).toLocalDate()
        }
    }

    /**
     * 记录 id → 装配好的展示行。
     *
     * 必须在这里一次性算好：早先在 items 内部临时调用
     * LifeBoardBuilder.build(listOf(单条), templates.value)，
     * 而 templates.value 在首帧可能还是空列表，模板查不到，
     * 结果卡片退化成「记 + 记录 id」。
     */
    val rowById = remember(records, templates) {
        val tp = templates.map { it.template }
        records.associate { r ->
            val b = LifeBoardBuilder.build(listOf(r.record), tp)
            r.record.id to (b.overdue + b.today + b.unscheduled + b.completed).firstOrNull()
        }
    }

    Column(Modifier.fillMaxSize().background(Paper)) {
        TopBar(title = "日历", onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
        ) {
            item(key = "month") {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${month.year} 年 ${month.monthValue} 月",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Ink,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { month = month.minusMonths(1) }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "上月", tint = InkSoft)
                    }
                    IconButton(onClick = { month = month.plusMonths(1) }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "下月", tint = InkSoft)
                    }
                }
            }

            item(key = "grid") {
                MonthGrid(
                    month = month,
                    counts = byDate.mapValues { it.value.size },
                    selected = selected,
                    onSelect = { selected = it }
                )
                Spacer(Modifier.height(12.dp))
            }

            val day = selected
            if (day != null) {
                val list = byDate[day].orEmpty()
                item(key = "dayheader") {
                    Text(
                        text = "${day.monthValue} 月 ${day.dayOfMonth} 日 · ${list.size} 条",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = InkSoft,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                }
                if (list.isEmpty()) {
                    item { Text("这天没有记录", fontSize = 13.sp, color = InkFaint, modifier = Modifier.padding(vertical = 20.dp)) }
                } else {
                    items(list, key = { it.record.id }) { ru ->
                        val row = rowById[ru.record.id]
                        LifeRecordCard(
                            iconText = row?.iconText ?: "记",
                            title = row?.title ?: ru.record.id.toString(),
                            subtitle = row?.subtitle,
                            fields = row?.cardFields.orEmpty(),
                            progress = row?.progress,
                            done = row?.done ?: false,
                            onClick = { onOpenRecord(ru.record.id) }
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}

/** 月历网格：7 列，周日开头。 */
@Composable
private fun MonthGrid(
    month: YearMonth,
    counts: Map<LocalDate, Int>,
    selected: LocalDate?,
    onSelect: (LocalDate) -> Unit
) {
    val first = month.atDay(1)
    // DayOfWeek 周一=1…周日=7；转成周日=0 的列偏移
    val leading = first.dayOfWeek.value % 7
    val days = month.lengthOfMonth()
    val cells = leading + days
    val rows = (cells + 6) / 7

    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            listOf("日", "一", "二", "三", "四", "五", "六").forEach { d ->
                Text(
                    text = d,
                    fontSize = 11.sp,
                    color = InkFaint,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).padding(vertical = 6.dp)
                )
            }
        }
        repeat(rows) { r ->
            Row(Modifier.fillMaxWidth()) {
                repeat(7) { c ->
                    val idx = r * 7 + c
                    val dayNum = idx - leading + 1
                    if (dayNum in 1..days) {
                        val date = month.atDay(dayNum)
                        val count = counts[date] ?: 0
                        DayCell(
                            day = dayNum,
                            count = count,
                            isToday = date == LocalDate.now(),
                            isSelected = date == selected,
                            onClick = { onSelect(date) },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Spacer(Modifier.weight(1f).aspectRatio(1f))
                    }
                }
            }
        }
    }
}

/**
 * 单日格子。
 *
 * 热度分 3 档（1 条 / 2-3 条 / 4+ 条）而不是 5 档：
 * 生活记录的密度远低于记账，5 档里八成格子都落在第一档，看不出差别。
 */
@Composable
private fun DayCell(
    day: Int,
    count: Int,
    isToday: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = when {
        isSelected -> Amber
        count >= 4 -> Amber.copy(alpha = 0.55f)
        count in 2..3 -> Amber.copy(alpha = 0.32f)
        count == 1 -> AmberSoft
        else -> androidx.compose.ui.graphics.Color.Transparent
    }
    Box(
        modifier
            .aspectRatio(1f)
            .padding(2.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = day.toString(),
            fontSize = 13.sp,
            fontWeight = if (isToday || isSelected) FontWeight.SemiBold else FontWeight.Normal,
            color = when {
                isSelected -> Ink
                count > 0 -> Ink
                else -> InkSoft
            }
        )
        if (isToday && !isSelected) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 4.dp)
                    .size(3.dp)
                    .clip(CircleShape)
                    .background(Amber)
            )
        }
    }
}

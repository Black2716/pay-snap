/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeStatsScreen.kt
 * 说明: 生活模块统计
 */

package com.black2716.paysnap.ui.life

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.black2716.paysnap.ui.components.AppCard
import com.black2716.paysnap.ui.components.EmptyState
import com.black2716.paysnap.ui.components.TopBar
import com.black2716.paysnap.ui.theme.Amber
import com.black2716.paysnap.ui.theme.AmberDeep
import com.black2716.paysnap.ui.theme.Card
import com.black2716.paysnap.ui.theme.AmberSoft
import com.black2716.paysnap.ui.theme.Ink
import com.black2716.paysnap.ui.theme.InkFaint
import com.black2716.paysnap.ui.theme.InkSoft
import com.black2716.paysnap.ui.theme.Line
import com.black2716.paysnap.ui.theme.Paper
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 统计页。
 *
 * 三块，都是 PalmNote 有而我方缺的：
 * 1. **近 7 天柱状图** —— 看节奏，比总数有用；
 * 2. **打卡热力** —— 近 12 周，看连续性；
 * 3. **各项目占比** —— 看分布是否失衡。
 *
 * 图表全部用 Compose 原生 Box 拼，不引第三方图表库
 * （PalmNote 也是 Canvas 自绘；我方场景更简单，连 Canvas 都不用）。
 */
@Composable
fun LifeStatsScreen(
    viewModel: LifeViewModel,
    onBack: () -> Unit
) {
    val records by viewModel.records.collectAsStateWithLifecycle()
    val templates by viewModel.templates.collectAsStateWithLifecycle()

    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()
    val dates = remember(records) {
        records.map { Instant.ofEpochMilli(it.record.occurredAt).atZone(zone).toLocalDate() }
    }

    if (records.isEmpty()) {
        Column(Modifier.fillMaxSize().background(Paper)) {
            TopBar(title = "统计", onBack = onBack)
            EmptyState(
                icon = Icons.Rounded.Insights,
                title = "还没有数据",
                hint = "记几条之后这里会出现趋势和分布"
            )
        }
        return
    }

    // 近 7 天
    val last7 = (6 downTo 0).map { today.minusDays(it.toLong()) }
    val weekCounts = last7.map { d -> dates.count { it == d } }
    val weekMax = weekCounts.maxOrNull()?.coerceAtLeast(1) ?: 1

    // 本月 / 上月 对比
    val monthStart = today.withDayOfMonth(1)
    val lastMonthStart = monthStart.minusMonths(1)
    val thisMonthCount = dates.count { !it.isBefore(monthStart) }
    val lastMonthCount = dates.count { !it.isBefore(lastMonthStart) && it.isBefore(monthStart) }
    val thisMonthActive = dates.filter { !it.isBefore(monthStart) }.distinct().size
    val lastMonthActive = dates.filter { !it.isBefore(lastMonthStart) && it.isBefore(monthStart) }.distinct().size

    // 近 12 周热力：按周分行，每行 7 天
    val heatDays = (83 downTo 0).map { today.minusDays(it.toLong()) }
    val heatCounts = heatDays.map { d -> dates.count { it == d } }
    val heatMax = heatCounts.maxOrNull()?.coerceAtLeast(1) ?: 1

    // 各模板占比
    val byTemplate = records.groupBy { it.record.templateId }
        .mapNotNull { (id, list) ->
            val name = templates.firstOrNull { it.template.id == id }?.template?.name ?: return@mapNotNull null
            name to list.size
        }
        .sortedByDescending { it.second }
    val total = byTemplate.sumOf { it.second }.coerceAtLeast(1)

    val activeDays = dates.distinct().size
    val streak = run {
        val days = dates.map { it.toEpochDay() }.distinct()
        com.black2716.paysnap.life.LifeDerived.streak(days, today.toEpochDay())
    }

    Column(Modifier.fillMaxSize().background(Paper)) {
        TopBar(title = "统计", onBack = onBack)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
        ) {
            // ---------- 概览 ----------
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricChip("总记录", records.size.toString(), Modifier.weight(1f))
                    MetricChip("活跃天数", activeDays.toString(), Modifier.weight(1f))
                    MetricChip("连续", "${streak}天", Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
            }

            // ---------- 本月 vs 上月 ----------
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    Column {
                        Text("本月 vs 上月", fontSize = 12.sp, color = InkFaint)
                        Spacer(Modifier.height(10.dp))
                        CompareRow("记录数", thisMonthCount, lastMonthCount)
                        Spacer(Modifier.height(8.dp))
                        CompareRow("活跃天数", thisMonthActive, lastMonthActive)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            // ---------- 近 7 天 ----------
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    Column {
                        Text("近 7 天", fontSize = 12.sp, color = InkFaint)
                        Spacer(Modifier.height(12.dp))
                        Row(
                            Modifier.fillMaxWidth().height(96.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            last7.forEachIndexed { i, d ->
                                val c = weekCounts[i]
                                Column(
                                    Modifier.weight(1f).fillMaxHeight(),
                                    verticalArrangement = Arrangement.Bottom,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = if (c > 0) c.toString() else "",
                                        fontSize = 10.sp,
                                        color = AmberDeep
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(((c.toFloat() / weekMax) * 62f).coerceAtLeast(if (c > 0) 4f else 2f).dp)
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(if (c > 0) Amber else Line.copy(alpha = 0.35f))
                                    )
                                    Spacer(Modifier.height(5.dp))
                                    Text(
                                        text = d.dayOfMonth.toString(),
                                        fontSize = 10.sp,
                                        color = if (d == today) AmberDeep else InkFaint,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            // ---------- 热力 ----------
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    Column {
                        Text("近 12 周", fontSize = 12.sp, color = InkFaint)
                        Spacer(Modifier.height(10.dp))
                        // 12 行 × 7 列：一行一周，纵向滚动正好对应时间顺序
                        heatCounts.chunked(7).forEach { week ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                week.forEach { c ->
                                    val alpha = when {
                                        c == 0 -> 0.12f
                                        else -> (0.25f + (c.toFloat() / heatMax) * 0.65f).coerceAtMost(0.9f)
                                    }
                                    Box(
                                        Modifier
                                            .weight(1f)
                                            .height(14.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(if (c == 0) Line.copy(alpha = 0.35f) else Amber.copy(alpha = alpha))
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                        Spacer(Modifier.height(4.dp))
                        Text("越深表示当天记录越多", fontSize = 10.sp, color = InkFaint)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            // ---------- 占比 ----------
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    Column {
                        Text("各项目占比", fontSize = 12.sp, color = InkFaint)
                        Spacer(Modifier.height(10.dp))
                        byTemplate.forEach { (name, count) ->
                            val pct = count * 100 / total
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(name, fontSize = 13.sp, color = Ink, modifier = Modifier.width(72.dp))
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .height(8.dp)
                                        .clip(CircleShape)
                                        .background(Line.copy(alpha = 0.3f))
                                ) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth((pct / 100f).coerceIn(0.02f, 1f))
                                            .height(8.dp)
                                            .clip(CircleShape)
                                            .background(Amber)
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text("$pct%", fontSize = 12.sp, color = InkSoft, modifier = Modifier.width(38.dp))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

/**
 * 一行环比。
 *
 * 三个信息缺一不可：本月值、变化量、方向。
 * 只给"↑12"用户不知道基数是多少；只给基数用户不知道比上月好还是差。
 *
 * 变化为 0 时不显示箭头 —— "↑0" 读起来像出了什么问题。
 */
@Composable
private fun CompareRow(label: String, current: Int, previous: Int) {
    val delta = current - previous
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 13.sp, color = InkSoft, modifier = Modifier.width(72.dp))
        Text(
            text = current.toString(),
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = Ink
        )
        Spacer(Modifier.width(8.dp))
        when {
            delta > 0 -> Text(
                text = "↑$delta",
                fontSize = 12.sp,
                color = com.black2716.paysnap.ui.theme.Income
            )
            delta < 0 -> Text(
                text = "↓${-delta}",
                fontSize = 12.sp,
                color = com.black2716.paysnap.ui.theme.Danger
            )
            else -> Text("持平", fontSize = 12.sp, color = InkFaint)
        }
        Spacer(Modifier.weight(1f))
        Text("上月 $previous", fontSize = 12.sp, color = InkFaint)
    }
}

@Composable
private fun MetricChip(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Card)
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        Spacer(Modifier.height(2.dp))
        Text(label, fontSize = 11.sp, color = InkFaint)
    }
}

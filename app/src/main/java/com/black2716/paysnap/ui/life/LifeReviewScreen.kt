/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeReviewScreen.kt
 * 说明: 生活模块月度回顾
 */

package com.black2716.paysnap.ui.life

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.black2716.paysnap.ui.components.AppCard
import com.black2716.paysnap.ui.components.EmptyState
import com.black2716.paysnap.ui.components.TopBar
import com.black2716.paysnap.ui.theme.AmberDeep
import com.black2716.paysnap.ui.theme.AmberSoft
import com.black2716.paysnap.ui.theme.Ink
import com.black2716.paysnap.ui.theme.InkFaint
import com.black2716.paysnap.ui.theme.InkSoft
import com.black2716.paysnap.ui.theme.Paper
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * 月度回顾。
 *
 * 只读叙事页：回顾**上一个完整月份**，不是当月 —— 当月还没过完，
 * 「这个月记了 3 次」没有参考价值。
 *
 * 借鉴 PalmNote 的回顾页定位（纯只读、不看操作入口），但指标按记账场景重选。
 */
@Composable
fun LifeReviewScreen(
    viewModel: LifeViewModel,
    onBack: () -> Unit
) {
    val records by viewModel.records.collectAsStateWithLifecycle()
    val templates by viewModel.templates.collectAsStateWithLifecycle()

    val lastMonth: YearMonth = YearMonth.now().minusMonths(1)
    val zone = ZoneId.systemDefault()
    val inMonth = records.filter {
        val d = Instant.ofEpochMilli(it.record.occurredAt).atZone(zone).toLocalDate()
        YearMonth.of(d.year, d.month) == lastMonth
    }

    val activeDays = inMonth
        .map { Instant.ofEpochMilli(it.record.occurredAt).atZone(zone).toLocalDate() }
        .distinct()
        .size

    val byTemplate = inMonth.groupBy { it.record.templateId }
        .mapNotNull { (id, list) ->
            val name = templates.firstOrNull { it.template.id == id }?.template?.name ?: return@mapNotNull null
            name to list.size
        }
        .sortedByDescending { it.second }

    Column(Modifier.fillMaxSize().background(Paper)) {
        TopBar(title = "上月回顾", onBack = onBack)

        if (inMonth.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.Spa,
                title = "${lastMonth.monthValue} 月没有记录",
                hint = "记一条，下个月这里就会有内容"
            )
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
        ) {
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    Column {
                        Text(
                            text = "${lastMonth.year} 年 ${lastMonth.monthValue} 月",
                            fontSize = 12.sp,
                            color = InkFaint
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = inMonth.size.toString(),
                                fontSize = 34.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Ink
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("条记录", fontSize = 13.sp, color = InkSoft, modifier = Modifier.padding(bottom = 6.dp))
                        }
                        Spacer(Modifier.height(6.dp))
                        Text("有 $activeDays 天在记录", fontSize = 13.sp, color = InkSoft)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            if (byTemplate.isNotEmpty()) {
                item {
                    AppCard(Modifier.fillMaxWidth()) {
                        Column {
                            Text("各项目分布", fontSize = 12.sp, color = InkFaint)
                            Spacer(Modifier.height(10.dp))
                            byTemplate.forEach { (name, count) ->
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(name, fontSize = 14.sp, color = Ink, modifier = Modifier.weight(1f))
                                    Text(
                                        text = "$count 次",
                                        fontSize = 13.sp,
                                        color = AmberDeep,
                                        modifier = Modifier
                                            .background(AmberSoft, androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

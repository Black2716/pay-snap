/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeScreen.kt
 * 说明: 生活模块首页（按类别分组展示）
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.black2716.paysnap.data.LifeCategory
import com.black2716.paysnap.life.LifeDisplayKind
import com.black2716.paysnap.life.LifeFieldContract
import com.black2716.paysnap.ui.components.AppCard
import com.black2716.paysnap.ui.components.EmptyState
import com.black2716.paysnap.ui.components.GroupTitle
import com.black2716.paysnap.ui.components.TopBar
import com.black2716.paysnap.ui.theme.Amber
import com.black2716.paysnap.ui.theme.AmberDeep
import com.black2716.paysnap.ui.theme.AmberSoft
import com.black2716.paysnap.ui.theme.Card
import com.black2716.paysnap.ui.theme.Ink
import com.black2716.paysnap.ui.theme.InkFaint
import com.black2716.paysnap.ui.theme.InkSoft
import com.black2716.paysnap.ui.theme.Line
import com.black2716.paysnap.ui.theme.Paper
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * 生活模块首页。
 *
 * 结构借鉴 PalmNote 的分类分组（计划 / 时间 / 记录），但视觉完全按本 App 的
 * 「米白底 + 金橙点缀」重做：不抄它的渐变壁纸与进度环。
 */
@Composable
fun LifeScreen(
    viewModel: LifeViewModel,
    onOpenRecord: (Long) -> Unit,
    onCreate: (Long) -> Unit,
    onOpenReview: () -> Unit = {}
) {
    val templates by viewModel.templates.collectAsStateWithLifecycle()
    val records by viewModel.records.collectAsStateWithLifecycle()

    Column(
        Modifier
            .fillMaxSize()
            .background(Paper)
    ) {
        TopBar(title = "生活") {
            IconButton(onClick = onOpenReview, modifier = Modifier.size(40.dp)) {
                Icon(
                    androidx.compose.material.icons.Icons.Rounded.Insights,
                    contentDescription = "上月回顾",
                    tint = InkSoft,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        if (templates.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.Add,
                title = "还没有生活模板",
                hint = "下拉刷新或重新打开应用，内置模板会自动创建"
            )
            return@Column
        }

        // 每个模板下挂一条最近记录，列表页就能直接看到进度，不用点进去
        val latestByTemplate = records.groupBy { it.record.templateId }
            .mapValues { (_, list) -> list.first() }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
        ) {
            LifeCategory.entries.forEach { category ->
                val group = templates.filter { it.template.category == category.name }
                if (group.isEmpty()) return@forEach

                item { GroupTitle(category.label) }

                items(group, key = { it.template.id }) { item ->
                    val latest = latestByTemplate[item.template.id]
                    TemplateCard(
                        title = item.template.name,
                        fields = item.fields,
                        latestValues = latest?.let {
                            com.black2716.paysnap.life.LifeFieldCodec.decodeValues(it.record.values)
                        }.orEmpty(),
                        latestTime = latest?.record?.occurredAt,
                        onClick = {
                            if (latest == null) onCreate(item.template.id)
                            else onOpenRecord(latest.record.id)
                        },
                        onAdd = { onCreate(item.template.id) }
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun TemplateCard(
    title: String,
    fields: List<com.black2716.paysnap.life.LifeFieldConfig>,
    latestValues: Map<String, String>,
    latestTime: Long?,
    onClick: () -> Unit,
    onAdd: () -> Unit
) {
    AppCard(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(AmberSoft),
                contentAlignment = Alignment.Center
            ) {
                Text(title.take(1), color = AmberDeep, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                // 卡片上只显示标了 showInCard 的字段，避免堆满
                val cardFields = fields.filter { it.showInCard }
                val preview = cardFields.mapNotNull { f ->
                    val raw = latestValues[f.key] ?: return@mapNotNull null
                    LifeValueFormatter.format(f, raw)
                }
                if (preview.isNotEmpty()) {
                    Text(preview.joinToString(" · "), fontSize = 12.sp, color = InkSoft)
                } else {
                    Text("还没有记录", fontSize = 12.sp, color = InkFaint)
                }
            }
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Amber)
                    .clickable(onClick = onAdd),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "新建", tint = Ink, modifier = Modifier.size(18.dp))
            }
        }
    }
}

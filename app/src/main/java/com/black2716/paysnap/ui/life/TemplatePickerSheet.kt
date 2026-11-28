/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: TemplatePickerSheet.kt
 * 说明: 新建记录时的模板选择面板
 */

package com.black2716.paysnap.ui.life

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.black2716.paysnap.data.LifeCategory
import com.black2716.paysnap.ui.theme.AmberSoft
import com.black2716.paysnap.ui.theme.AmberDeep
import com.black2716.paysnap.ui.theme.Card
import com.black2716.paysnap.ui.theme.Ink
import com.black2716.paysnap.ui.theme.InkFaint
import com.black2716.paysnap.ui.theme.Paper

/**
 * 模板选择面板。
 *
 * 按「计划 / 时间 / 记录」分组平铺，点一下就进对应的新建表单。
 *
 * 必须能滚动：模板从 6 个涨到 19 个之后，一屏放不下，
 * 大字号或小屏上更糟 —— 固定高度的 Column 会直接把「记录」整组裁掉，
 * 用户以为那三类不存在。LazyColumn 加高度上限，超出部分自己滚。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemplatePickerSheet(
    templates: List<LifeViewModel.TemplateUi>,
    onDismiss: () -> Unit,
    onPick: (Long) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Paper
    ) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("新建", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                Spacer(Modifier.weight(1f))
                Text("${templates.size} 种", fontSize = 12.sp, color = InkFaint)
            }
            Spacer(Modifier.height(10.dp))

            LazyColumn(Modifier.heightIn(max = 520.dp)) {
                LifeCategory.entries.forEach { cat ->
                    val group = templates.filter { it.template.category == cat.name }
                    if (group.isEmpty()) return@forEach
                    item(key = "h-${cat.name}") {
                        Text(
                            cat.label,
                            fontSize = 12.sp,
                            color = InkFaint,
                            modifier = Modifier.padding(vertical = 6.dp)
                        )
                    }
                    // 两个一行，靠 groupBy 后的下标而非 chunked，
                    // 这样 LazyColumn 的 key 稳定，增删模板不会让整列重建。
                    val rows = group.chunked(2)
                    items(rows.size, key = { i -> "r-${cat.name}-${rows[i].first().template.id}" }) { i ->
                        val pair = rows[i]
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            pair.forEach { item ->
                                TemplateTile(item, Modifier.weight(1f)) { onPick(item.template.id) }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
                item(key = "tail") { Spacer(Modifier.height(20.dp)) }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun TemplateTile(
    item: LifeViewModel.TemplateUi,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Card)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(AmberSoft),
            contentAlignment = Alignment.Center
        ) {
            Text(
                item.template.name.take(1),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = AmberDeep
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            item.template.name,
            fontSize = 14.sp,
            color = Ink,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
    }
}

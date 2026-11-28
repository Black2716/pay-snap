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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
 * 不用下拉菜单：六个模板一屏放得下，多一步展开反而慢。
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
            Text("新建", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Spacer(Modifier.height(14.dp))

            LifeCategory.entries.forEach { cat ->
                val group = templates.filter { it.template.category == cat.name }
                if (group.isEmpty()) return@forEach
                Text(cat.label, fontSize = 12.sp, color = InkFaint, modifier = Modifier.padding(vertical = 6.dp))
                group.chunked(2).forEach { pair ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        pair.forEach { item ->
                            Row(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Card)
                                    .clickable { onPick(item.template.id) }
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
                                Text(item.template.name, fontSize = 14.sp, color = Ink, maxLines = 1)
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

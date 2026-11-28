/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeTemplateManageScreen.kt
 * 说明: 生活模板管理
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.black2716.paysnap.data.LifeCategory
import com.black2716.paysnap.data.LifeTemplate
import com.black2716.paysnap.ui.components.AppCard
import com.black2716.paysnap.ui.components.ConfirmDialog
import com.black2716.paysnap.ui.components.EmptyState
import com.black2716.paysnap.ui.components.TopBar
import com.black2716.paysnap.ui.theme.Amber
import com.black2716.paysnap.ui.theme.AmberDeep
import com.black2716.paysnap.ui.theme.AmberSoft
import com.black2716.paysnap.ui.theme.Card
import com.black2716.paysnap.ui.theme.Ink
import com.black2716.paysnap.ui.theme.InkFaint
import com.black2716.paysnap.ui.theme.InkSoft
import com.black2716.paysnap.ui.theme.Paper

/**
 * 模板管理。
 *
 * 三件事：启用/停用、改字段、增删自建模板。
 *
 * 为什么内置模板也能停用：六个内置不一定都用得上，
 * 全部常驻主页会让"待安排"区变成杂物间。
 * 但内置模板**不能删** —— 它是种子数据的一部分，
 * 删了下次同步会重新长出来，反而制造困惑。
 */
@Composable
fun LifeTemplateManageScreen(
    viewModel: LifeViewModel,
    onEditFields: (Long) -> Unit,
    onBack: () -> Unit
) {
    val templates by viewModel.templates.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<LifeTemplate?>(null) }

    Column(Modifier.fillMaxSize().background(Paper)) {
        TopBar(title = "模板管理", onBack = onBack) {
            IconButton(onClick = { onEditFields(0L) }, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Rounded.Add, contentDescription = "新建模板", tint = InkSoft, modifier = Modifier.size(22.dp))
            }
        }

        if (templates.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.Add,
                title = "还没有模板",
                hint = "点右上角加号建一个"
            )
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
        ) {
            LifeCategory.entries.forEach { cat ->
                val group = templates.filter { it.template.category == cat.name }
                if (group.isEmpty()) return@forEach
                item(key = "h-${cat.name}") {
                    Text(
                        cat.label,
                        fontSize = 12.sp,
                        color = InkFaint,
                        modifier = Modifier.padding(top = 10.dp, bottom = 6.dp)
                    )
                }
                items(group, key = { it.template.id }) { item ->
                    TemplateManageRow(
                        item = item,
                        onToggle = { viewModel.toggleTemplate(item.template) },
                        onEdit = { onEditFields(item.template.id) },
                        onDelete = { pendingDelete = item.template }
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }

    pendingDelete?.let { tpl ->
        ConfirmDialog(
            title = "删除「${tpl.name}」？",
            text = "只删除模板本身。若它下面还有记录，会先提示你处理记录。",
            confirmText = "删除",
            danger = true,
            onDismiss = { pendingDelete = null },
            onConfirm = {
                viewModel.deleteTemplate(tpl)
                pendingDelete = null
            }
        )
    }
}

@Composable
private fun TemplateManageRow(
    item: LifeViewModel.TemplateUi,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    AppCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(AmberSoft),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    item.template.name.take(1),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AmberDeep
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.template.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (item.template.enabled) Ink else InkFaint
                    )
                    if (item.template.builtIn) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "内置",
                            fontSize = 10.sp,
                            color = AmberDeep,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(AmberSoft)
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
                Text(
                    "${item.fields.size} 个字段",
                    fontSize = 11.sp,
                    color = InkFaint
                )
            }
            IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.Edit, contentDescription = "编辑字段", tint = InkSoft, modifier = Modifier.size(18.dp))
            }
            if (!item.template.builtIn) {
                IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "删除",
                        tint = com.black2716.paysnap.ui.theme.Danger,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            // 不要给 Switch 强制宽高：Material3 的开关内部按固定尺寸排布滑块，
            // 外部压缩会把轨道拉变形（滑块停在左边但轨道已填满，状态看不出真假）。
            Switch(
                checked = item.template.enabled,
                onCheckedChange = { onToggle() }
            )
        }
    }
}

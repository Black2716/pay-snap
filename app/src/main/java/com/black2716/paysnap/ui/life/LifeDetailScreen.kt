/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeDetailScreen.kt
 * 说明: 生活记录详情（含派生值）
 */

package com.black2716.paysnap.ui.life

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.black2716.paysnap.life.LifeFieldCodec
import com.black2716.paysnap.life.LifeDerived
import com.black2716.paysnap.ui.components.AppCard
import com.black2716.paysnap.ui.components.ConfirmDialog
import com.black2716.paysnap.ui.components.TopBar
import com.black2716.paysnap.ui.theme.Amber
import com.black2716.paysnap.ui.theme.Ink
import com.black2716.paysnap.ui.theme.InkFaint
import com.black2716.paysnap.ui.theme.InkSoft
import com.black2716.paysnap.ui.theme.Paper

/**
 * 记录详情。
 *
 * 原型里这一页很厚（头图、分区、分享图）。这里只保留记账 App 真正需要的：
 * 字段值 + 进度条 + 派生值。视觉层级用字重和留白做，不加装饰。
 */
@Composable
fun LifeDetailScreen(
    viewModel: LifeViewModel,
    recordId: Long,
    onBack: () -> Unit,
    onEdit: () -> Unit = {}
) {
    val templates by viewModel.templates.collectAsStateWithLifecycle()
    val records by viewModel.records.collectAsStateWithLifecycle()

    val item = records.firstOrNull { it.record.id == recordId }
    if (item == null) {
        Column(Modifier.fillMaxSize().background(Paper)) {
            TopBar(title = "详情", onBack = onBack)
            Text("记录不存在或已删除", color = InkSoft, modifier = Modifier.padding(16.dp))
        }
        return
    }

    val template = templates.firstOrNull { it.template.id == item.record.templateId }
    val values = LifeFieldCodec.decodeValues(item.record.values)
    val fields = template?.fields.orEmpty()

    // 进度：契约里标了 progressPart / progressTotal 的字段
    val part = fields.firstOrNull { it.progressPart }?.key?.let { values[it]?.toLongOrNull() }
    val total = fields.firstOrNull { it.progressTotal }?.key?.let { values[it]?.toLongOrNull() }
    val percent = LifeDerived.percent(part, total)
    val remaining = LifeDerived.remaining(part, total)

    var confirmDelete by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(Paper)) {
        TopBar(title = template?.template?.name ?: "详情", onBack = onBack) {
            // 编辑放在删除左边：删除是不可逆的破坏性操作，不该占最顺手的位置
            IconButton(onClick = onEdit, modifier = Modifier.size(40.dp)) {
                Icon(
                    Icons.Rounded.Edit,
                    contentDescription = "编辑",
                    tint = InkSoft,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(onClick = { confirmDelete = true }, modifier = Modifier.size(40.dp)) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = "删除",
                    tint = InkSoft,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        if (confirmDelete) {
            // 没有回收站，所以必须二次确认 —— 误触就是永久丢失。
            ConfirmDialog(
                title = "删除这条记录？",
                text = "删除后无法恢复。",
                confirmText = "删除",
                danger = true,
                onDismiss = { confirmDelete = false },
                onConfirm = {
                    viewModel.deleteRecord(recordId)
                    onBack()
                }
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
        ) {
            if (percent != null) {
                item {
                    AppCard(Modifier.fillMaxWidth()) {
                        Column {
                            Text(
                                text = "已完成 $percent%",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Ink
                            )
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { percent / 100f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = Amber,
                                trackColor = Color(0x22000000)
                            )
                            if (remaining != null) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "还差 " + com.black2716.paysnap.util.Money.format(remaining),
                                    fontSize = 12.sp,
                                    color = InkSoft
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }

            items(fields.filter { it.derived == null }, key = { it.key }) { field ->
                LifeFieldRow(field, values[field.key].orEmpty())
            }

            item {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "记录于 " + LifeValueFormatter.formatDate(item.record.occurredAt),
                    fontSize = 12.sp,
                    color = InkFaint
                )
            }
        }
    }
}

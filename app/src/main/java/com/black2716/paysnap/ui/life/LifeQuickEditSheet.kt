/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeQuickEditSheet.kt
 * 说明: 列表卡片上的内联快捷编辑弹层
 */

package com.black2716.paysnap.ui.life

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.black2716.paysnap.life.LifeFieldConfig
import com.black2716.paysnap.life.LifeFieldType
import com.black2716.paysnap.life.LifeQuickEdit
import com.black2716.paysnap.ui.theme.Amber
import com.black2716.paysnap.ui.theme.Card
import com.black2716.paysnap.ui.theme.Ink
import com.black2716.paysnap.ui.theme.InkFaint
import com.black2716.paysnap.ui.theme.InkSoft
import com.black2716.paysnap.ui.theme.Line
import com.black2716.paysnap.ui.theme.Paper
import com.black2716.paysnap.util.Money

/**
 * 快捷编辑弹层。
 *
 * 交互原则：**能一步完成的就不要确认**。
 * 评分点星、开关拨动、选项点选都是一次点击就落库并关闭；
 * 只有金额和数字要键盘输入，所以它们带一个"存"按钮 —— 边打字边保存会把 12 存成 1。
 *
 * 关掉弹层不会丢已发生的修改：每次 onCommit 都是一次独立的数据库写入，
 * 不存在"打开弹层改了一堆再统一保存"的事务。这样中途返回也不会白改。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LifeQuickEditSheet(
    templateName: String,
    fields: List<LifeFieldConfig>,
    values: Map<String, String>,
    onCommit: (key: String, value: String) -> Unit,
    onDismiss: () -> Unit,
    onOpenDetail: () -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val editable = remember(fields) { LifeQuickEdit.editable(fields) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Paper
    ) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "快速改",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Ink,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = templateName,
                    fontSize = 12.sp,
                    color = InkFaint
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "改完直接生效，不用进详情页",
                fontSize = 12.sp,
                color = InkFaint
            )
            Spacer(Modifier.height(14.dp))

            if (editable.isEmpty()) {
                Text(
                    text = "这个模板只有文字字段，去详情页改更合适",
                    fontSize = 13.sp,
                    color = InkSoft
                )
                Spacer(Modifier.height(14.dp))
            }

            editable.forEach { field ->
                QuickFieldRow(
                    field = field,
                    value = values[field.key].orEmpty(),
                    onCommit = { v -> onCommit(field.key, v) }
                )
                Spacer(Modifier.height(10.dp))
            }

            Spacer(Modifier.height(4.dp))
            TextButton(onClick = onOpenDetail) {
                Text("打开详情页改其他字段", fontSize = 13.sp, color = InkSoft)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun QuickFieldRow(
    field: LifeFieldConfig,
    value: String,
    onCommit: (String) -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Card)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(field.label, fontSize = 12.sp, color = InkFaint)
        Spacer(Modifier.height(8.dp))

        when (field.type) {
            LifeFieldType.BOOLEAN -> {
                // 完成字段用两个大胶囊而不是开关：开关在手滑时容易拨错，
                // 而"完成"是这条记录最重的状态，值得显式点两次确认之一
                val done = value == "true"
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(false to "未完成", true to "已完成").forEach { (v, label) ->
                        val on = done == v
                        Text(
                            text = label,
                            fontSize = 13.sp,
                            color = if (on) Ink else InkSoft,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (on) Amber else Paper)
                                .clickable { onCommit(if (v) "true" else "false") }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            LifeFieldType.RATING -> {
                val current = value.toIntOrNull() ?: 0
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..5).forEach { star ->
                        Text(
                            text = "★",
                            fontSize = 26.sp,
                            color = if (current >= star) Amber else Line,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onCommit(star.toString()) }
                                .padding(horizontal = 2.dp)
                        )
                    }
                }
            }

            LifeFieldType.SELECT -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    field.options.forEach { opt ->
                        val on = opt == value
                        Text(
                            text = opt,
                            fontSize = 13.sp,
                            color = if (on) Ink else InkSoft,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (on) Amber else Paper)
                                .clickable { onCommit(opt) }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            LifeFieldType.MONEY, LifeFieldType.NUMBER -> {
                // 初值按显示口径转换：库里金额存"分"，输入框里要看到"12"
                val initial = if (field.type == LifeFieldType.MONEY) {
                    value.toLongOrNull()?.let { Money.centsToInput(it) } ?: ""
                } else {
                    value
                }
                var text by remember(field.key) { mutableStateOf(initial) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = {
                            Text(
                                text = if (field.type == LifeFieldType.MONEY) "单位：元" else "",
                                fontSize = 13.sp,
                                color = InkFaint
                            )
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (field.type == LifeFieldType.MONEY) {
                                KeyboardType.Decimal
                            } else {
                                KeyboardType.Number
                            }
                        )
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = {
                        val stored = if (field.type == LifeFieldType.MONEY) {
                            Money.inputToCents(text).toString()
                        } else {
                            text.trim()
                        }
                        onCommit(stored)
                    }) {
                        Text("存", fontSize = 14.sp, color = if (text.isBlank()) InkFaint else Ink)
                    }
                }
            }

            else -> Unit
        }
    }
}

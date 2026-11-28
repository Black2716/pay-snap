/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeFormFields.kt
 * 说明: 按字段契约渲染的表单控件与只读展示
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
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.black2716.paysnap.life.LifeFieldConfig
import com.black2716.paysnap.life.LifeFieldContract
import com.black2716.paysnap.life.LifeFieldType
import com.black2716.paysnap.ui.theme.Amber
import com.black2716.paysnap.ui.theme.AmberSoft
import com.black2716.paysnap.ui.theme.Card
import com.black2716.paysnap.ui.theme.Ink
import com.black2716.paysnap.ui.theme.InkFaint
import com.black2716.paysnap.ui.theme.InkSoft
import com.black2716.paysnap.ui.theme.Line

/**
 * 表单字段渲染。
 *
 * **四种渲染分派的落点**：这里按 [LifeFieldContract] 查到的 InputKind 决定控件，
 * 而不是对每个字段写 if-else。加一种字段类型只需在契约表里加一行，
 * 表单、详情、卡片三处自动跟上。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LifeFieldInput(
    field: LifeFieldConfig,
    value: String,
    onChange: (String) -> Unit
) {
    val contract = LifeFieldContract.of(field.type)

    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = field.label + if (field.required) " *" else "",
                fontSize = 12.sp,
                color = InkSoft
            )
        }
        Spacer(Modifier.height(6.dp))

        when (contract.input) {
            com.black2716.paysnap.life.LifeInputKind.TEXT_LINE,
            com.black2716.paysnap.life.LifeInputKind.NUMBER,
            com.black2716.paysnap.life.LifeInputKind.MONEY -> OutlinedTextField(
                value = value,
                onValueChange = onChange,
                modifier = Modifier.fillMaxWidth(),
                placeholder = {
                    Text(
                        field.placeholder.ifBlank { if (contract.input == com.black2716.paysnap.life.LifeInputKind.MONEY) "单位：元" else "" },
                        fontSize = 13.sp,
                        color = InkFaint
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = when (contract.input) {
                        com.black2716.paysnap.life.LifeInputKind.NUMBER -> KeyboardType.Number
                        com.black2716.paysnap.life.LifeInputKind.MONEY -> KeyboardType.Decimal
                        else -> KeyboardType.Text
                    }
                )
            )

            com.black2716.paysnap.life.LifeInputKind.TOGGLE -> Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Switch(checked = value == "true", onCheckedChange = { onChange(if (it) "true" else "false") })
            }

            com.black2716.paysnap.life.LifeInputKind.OPTION_CHIPS -> {
                val selected = value.split(",").filter { it.isNotBlank() }.toSet()
                Column {
                    field.options.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { opt ->
                                val on = opt in selected
                                Text(
                                    text = opt,
                                    fontSize = 13.sp,
                                    color = if (on) Ink else InkSoft,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (on) Amber else Card)
                                        .clickable {
                                            val next = if (on) selected - opt else selected + opt
                                            onChange(next.joinToString(","))
                                        }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }

            com.black2716.paysnap.life.LifeInputKind.STARS -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..5).forEach { star ->
                    val on = (value.toIntOrNull() ?: 0) >= star
                    Text(
                        text = "★",
                        fontSize = 26.sp,
                        color = if (on) Amber else Line,
                        modifier = Modifier.clickable { onChange(star.toString()) }
                    )
                }
            }

            com.black2716.paysnap.life.LifeInputKind.DATE_PICKER -> {
                // 快捷项 + 完整日历。快捷项解决 90% 的场景（今天/昨天/前天），
                // 其余走 Material3 的 DatePicker —— 自己画日历容易在跨月、闰年上出错。
                var showPicker by remember { mutableStateOf(false) }
                val current = value.toLongOrNull()

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0L to "今天", -1L to "昨天", -2L to "前天").forEach { (offset, label) ->
                        val day = java.time.LocalDate.now().plusDays(offset).toEpochDay()
                        val on = current != null && current / 86_400_000L == day
                        Text(
                            text = label,
                            fontSize = 13.sp,
                            color = if (on) Ink else InkSoft,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (on) Amber else Card)
                                .clickable { onChange((day * 86_400_000L).toString()) }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                    // 已有值但不在三个快捷项里时，显示实际日期
                    val custom = current != null && run {
                        val d = current / 86_400_000L
                        d != java.time.LocalDate.now().toEpochDay() &&
                            d != java.time.LocalDate.now().minusDays(1).toEpochDay() &&
                            d != java.time.LocalDate.now().minusDays(2).toEpochDay()
                    }
                    Text(
                        text = if (custom) LifeValueFormatter.formatDate(current!!) else "选日期",
                        fontSize = 13.sp,
                        color = if (custom) Ink else InkSoft,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (custom) Amber else Card)
                            .clickable { showPicker = true }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }

                if (showPicker) {
                    val state = rememberDatePickerState(
                        initialSelectedDateMillis = current ?: System.currentTimeMillis()
                    )
                    DatePickerDialog(
                        onDismissRequest = { showPicker = false },
                        confirmButton = {
                            TextButton(onClick = {
                                // Material3 返回的是 UTC 当日 0 点；用 epochDay 换算到本地日，
                                // 否则东八区会把"今天"记成昨天。
                                val millis = state.selectedDateMillis
                                if (millis != null) {
                                    val day = java.time.Instant.ofEpochMilli(millis)
                                        .atZone(java.time.ZoneOffset.UTC).toLocalDate().toEpochDay()
                                    onChange((day * 86_400_000L).toString())
                                }
                                showPicker = false
                            }) { Text("确定") }
                        },
                        dismissButton = {
                            TextButton(onClick = { showPicker = false }) { Text("取消") }
                        }
                    ) {
                        DatePicker(state = state)
                    }
                }
            }

            else -> OutlinedTextField(
                value = value,
                onValueChange = onChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }
    }
}

/** 只读展示一个字段（详情页用）。 */
@Composable
fun LifeFieldRow(field: LifeFieldConfig, value: String) {
    val text = LifeValueFormatter.format(field, value)
    if (text.isBlank()) return
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(field.label, fontSize = 13.sp, color = InkSoft, modifier = Modifier.width(96.dp))
        Text(text, fontSize = 14.sp, color = Ink, fontWeight = FontWeight.Medium)
    }
}

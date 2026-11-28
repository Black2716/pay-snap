/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeTemplateEditScreen.kt
 * 说明: 模板字段编辑器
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import com.black2716.paysnap.life.LifeFieldCodec
import com.black2716.paysnap.life.LifeFieldConfig
import com.black2716.paysnap.life.LifeFieldRole
import com.black2716.paysnap.life.LifeFieldType
import com.black2716.paysnap.ui.components.PrimaryButton
import com.black2716.paysnap.ui.components.TopBar
import com.black2716.paysnap.ui.theme.Amber
import com.black2716.paysnap.ui.theme.AmberDeep
import com.black2716.paysnap.ui.theme.AmberSoft
import com.black2716.paysnap.ui.theme.Card
import com.black2716.paysnap.ui.theme.Danger
import com.black2716.paysnap.ui.theme.Ink
import com.black2716.paysnap.ui.theme.InkFaint
import com.black2716.paysnap.ui.theme.InkSoft
import com.black2716.paysnap.ui.theme.Paper

/**
 * 模板字段编辑器。
 *
 * @param templateId 0 表示新建模板；否则编辑已有模板的字段。
 *
 * 只让用户配三样：**名称、类型、语义角色**。
 * 不做「必填 / 默认值 / 单位 / 占位符」这些细项 ——
 * 它们对 90% 的自建模板没有意义，却会让这个页面变成十来个输入框的表单地狱。
 * PalmNote 做了一整套字段库（LifeFieldLibraryScreen），那是给重度用户的产品，
 * 本 App 的定位是「够用就好」。
 */
@Composable
fun LifeTemplateEditScreen(
    viewModel: LifeViewModel,
    templateId: Long,
    onDone: () -> Unit
) {
    val templates by viewModel.templates.collectAsStateWithLifecycle()
    val existing: LifeTemplate? = templates.firstOrNull { it.template.id == templateId }?.template

    var name by remember { mutableStateOf(existing?.name ?: "") }
    var category by remember { mutableStateOf(existing?.category ?: LifeCategory.PLAN.name) }
    val fields = remember {
        mutableStateListOf<LifeFieldConfig>().apply {
            // existing 是实体，字段定义在 fieldsConfig 的 JSON 里，要先解码
            existing?.let { addAll(LifeFieldCodec.decodeFields(it.fieldsConfig)) }
            if (isEmpty()) {
                // 新建时给两个最常用字段，避免用户面对一张空表不知从哪下手
                add(LifeFieldConfig("title", "标题", LifeFieldType.TEXT, required = true, showInCard = true, role = LifeFieldRole.TITLE))
                add(LifeFieldConfig("due", "日期", LifeFieldType.DATE, role = LifeFieldRole.DUE))
            }
        }
    }
    var showAdd by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(Paper)) {
        TopBar(title = if (templateId == 0L) "新建模板" else "编辑字段", onBack = onDone)

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
        ) {
            item(key = "name") {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("模板名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
            }

            item(key = "cat") {
                Text("分类", fontSize = 12.sp, color = InkSoft)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LifeCategory.entries.forEach { c ->
                        val on = category == c.name
                        Text(
                            c.label,
                            fontSize = 13.sp,
                            color = if (on) Ink else InkSoft,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (on) Amber else Card)
                                .clickable { category = c.name }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
            }

            item(key = "fieldheader") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("字段", fontSize = 12.sp, color = InkSoft, modifier = Modifier.weight(1f))
                    Text(
                        "添加",
                        fontSize = 12.sp,
                        color = AmberDeep,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(AmberSoft)
                            .clickable { showAdd = true }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
            }

            items(fields, key = { it.key }) { f ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Card)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(f.label, fontSize = 14.sp, color = Ink, fontWeight = FontWeight.Medium)
                        Text(
                            f.type.name + if (f.role != LifeFieldRole.PLAIN) " · ${f.role.name}" else "",
                            fontSize = 11.sp,
                            color = InkFaint
                        )
                    }
                    androidx.compose.material3.IconButton(
                        onClick = { fields.removeAll { it.key == f.key } },
                        modifier = Modifier.size(32.dp)
                    ) {
                        androidx.compose.material3.Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "移除字段",
                            tint = Danger,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }

        Column(Modifier.padding(16.dp)) {
            PrimaryButton(
                text = if (templateId == 0L) "创建" else "保存",
                onClick = {
                    when {
                        name.isBlank() -> viewModel.showMessage("请填模板名称")
                        fields.isEmpty() -> viewModel.showMessage("至少保留一个字段")
                        templateId == 0L -> {
                            viewModel.createTemplate(name, category, fields.toList())
                            onDone()
                        }
                        existing != null -> {
                            viewModel.updateTemplateFields(existing, fields.toList())
                            onDone()
                        }
                    }
                }
            )
        }
    }

    if (showAdd) {
        AddFieldDialog(
            onDismiss = { showAdd = false },
            onAdd = { label, type, role ->
                // key 用时间戳保证唯一；同名标签允许存在（比如两个"备注"）
                fields.add(
                    LifeFieldConfig(
                        key = "f${System.currentTimeMillis()}",
                        label = label,
                        type = type,
                        showInCard = role == LifeFieldRole.TITLE,
                        role = role
                    )
                )
                showAdd = false
            }
        )
    }
}

/** 添加字段的对话框：名称 + 类型 + 角色，三项足够表达一个字段。 */
@Composable
private fun AddFieldDialog(
    onDismiss: () -> Unit,
    onAdd: (String, LifeFieldType, LifeFieldRole) -> Unit
) {
    var label by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(LifeFieldType.TEXT) }
    var role by remember { mutableStateOf(LifeFieldRole.PLAIN) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Card,
        title = { Text("添加字段") },
        text = {
            Column {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("字段名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Text("类型", fontSize = 12.sp, color = InkSoft)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(LifeFieldType.TEXT, LifeFieldType.DATE, LifeFieldType.BOOLEAN).forEach { t ->
                        Chip(t.name, type == t) { type = t }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(LifeFieldType.NUMBER, LifeFieldType.MONEY, LifeFieldType.SELECT).forEach { t ->
                        Chip(t.name, type == t) { type = t }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("作用", fontSize = 12.sp, color = InkSoft)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip("标题", role == LifeFieldRole.TITLE) { role = LifeFieldRole.TITLE }
                    Chip("完成", role == LifeFieldRole.DONE) { role = LifeFieldRole.DONE }
                    Chip("日期", role == LifeFieldRole.DUE) { role = LifeFieldRole.DUE }
                    Chip("普通", role == LifeFieldRole.PLAIN) { role = LifeFieldRole.PLAIN }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (label.isNotBlank()) onAdd(label.trim(), type, role)
            }) { Text("添加", color = AmberDeep, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = InkSoft) }
        }
    )
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text,
        fontSize = 12.sp,
        color = if (selected) Ink else InkSoft,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) Amber else Card)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp)
    )
}

/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeCreateScreen.kt
 * 说明: 新建生活记录（按模板动态渲染表单）
 */

package com.black2716.paysnap.ui.life

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.black2716.paysnap.ui.components.PrimaryButton
import com.black2716.paysnap.ui.components.TopBar
import com.black2716.paysnap.ui.theme.InkSoft
import com.black2716.paysnap.ui.theme.Paper

/**
 * 新建记录。
 *
 * 表单完全由模板的字段配置驱动 —— 页面里没有一行"如果是存钱计划就…"的分支。
 * 这是整个生活模块最关键的收益：加新工具不需要改这个页面。
 */
@Composable
fun LifeCreateScreen(
    viewModel: LifeViewModel,
    templateId: Long,
    onDone: () -> Unit
) {
    val templates by viewModel.templates.collectAsStateWithLifecycle()
    val template = templates.firstOrNull { it.template.id == templateId }

    if (template == null) {
        Column(Modifier.fillMaxSize().background(Paper)) {
            TopBar(title = "新建", onBack = onDone)
            Text("模板不存在", color = InkSoft, modifier = Modifier.padding(16.dp))
        }
        return
    }

    // 用 mutableStateMapOf 而不是 remember { mutableStateOf(mapOf()) }：
    // 后者每次改一个字段都要复制整个 map，输入量一多就明显卡顿。
    val values = remember { mutableStateMapOf<String, String>() }
    // 默认值预填
    remember(template) {
        template.fields.forEach { f ->
            if (f.defaultValue.isNotBlank()) values[f.key] = f.defaultValue
        }
        true
    }
    var occurredAt by remember { mutableStateOf(System.currentTimeMillis()) }

    // 生活模块有自己的 ViewModel，它的 message 不会被 Root 的 Snackbar 消费，
    // 所以本页要自己接一个 —— 否则必填校验拦住了保存，用户却看不到为什么。
    val snackbar = remember { SnackbarHostState() }
    val msg by viewModel.message.collectAsStateWithLifecycle()
    LaunchedEffect(msg) {
        msg?.let {
            snackbar.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(Paper)) {
        TopBar(title = template.template.name, onBack = onDone)

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
        ) {
            items(template.fields, key = { it.key }) { field ->
                LifeFieldInput(
                    field = field,
                    value = values[field.key].orEmpty(),
                    onChange = { values[field.key] = it }
                )
            }
        }

        Column(Modifier.padding(16.dp)) {
            PrimaryButton(
                text = "保存",
                onClick = {
                    val missing = template.fields
                        .filter { it.required && values[it.key].isNullOrBlank() }
                        .map { it.label }
                    if (missing.isNotEmpty()) {
                        viewModel.showMessage("请填写：${missing.joinToString("、")}")
                    } else {
                        viewModel.createRecord(templateId, values.toMap(), occurredAt)
                        onDone()
                    }
                }
            )
        }
    }
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter)
        )
    }
}

/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeEditScreen.kt
 * 说明: 编辑已有的生活记录
 */

package com.black2716.paysnap.ui.life

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.black2716.paysnap.life.LifeFieldCodec
import com.black2716.paysnap.ui.components.PrimaryButton
import com.black2716.paysnap.ui.components.TopBar
import com.black2716.paysnap.ui.theme.InkSoft
import com.black2716.paysnap.ui.theme.Paper

/**
 * 编辑已有记录。
 *
 * 与 [LifeCreateScreen] 共用同一套契约驱动表单（[LifeFieldInput]），差别只有三点：
 * 1. 初值来自已存的 values，而不是字段默认值；
 * 2. 保存走 updateRecord 而不是 createRecord；
 * 3. 保留原来的 occurredAt —— 编辑内容不该改变记录的业务时间。
 *
 * 为什么不把两个页面合并成一个带可选参数的：
 * 合并会让新建与编辑的必填校验、初值来源、保存动作三条分支交织在一起，
 * 而它们本来是完全独立的流程。两个薄页面共用一个表单控件，比一个厚页面清晰。
 */
@Composable
fun LifeEditScreen(
    viewModel: LifeViewModel,
    recordId: Long,
    onDone: () -> Unit
) {
    val templates by viewModel.templates.collectAsStateWithLifecycle()
    val records by viewModel.records.collectAsStateWithLifecycle()

    val item = records.firstOrNull { it.record.id == recordId }
    val template = item?.let { r -> templates.firstOrNull { it.template.id == r.record.templateId } }

    if (item == null || template == null) {
        Column(Modifier.fillMaxSize().background(Paper)) {
            TopBar(title = "编辑", onBack = onDone)
            Text(
                text = if (item == null) "记录不存在或已删除" else "模板已删除，无法编辑",
                color = InkSoft,
                modifier = Modifier.padding(16.dp)
            )
        }
        return
    }

    // 已存值作为初值。用 remember(recordId) 而不是 remember(template)：
    // 换了记录要按新 id 重新取一次，否则会沿用上一条的状态。
    val values = remember(recordId) {
        mutableStateMapOf<String, String>().apply {
            putAll(LifeFieldCodec.decodeValues(item.record.values))
        }
    }
    // 业务时间保持原值：编辑内容不应把「11 月 3 日记的事」变成「今天记的」
    var occurredAt by remember(recordId) { mutableStateOf(item.record.occurredAt) }
    val snapshot = item.record

    // 与新建页同理：生活模块的 message 不走 Root 的 Snackbar，本页自己接。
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
        TopBar(title = "编辑 · " + template.template.name, onBack = onDone)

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
                text = "保存修改",
                onClick = {
                    val missing = template.fields
                        .filter { it.required && values[it.key].isNullOrBlank() }
                        .map { it.label }
                    if (missing.isNotEmpty()) {
                        viewModel.showMessage("请填写：" + missing.joinToString("、"))
                    } else {
                        viewModel.updateRecord(snapshot, values.toMap(), occurredAt)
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

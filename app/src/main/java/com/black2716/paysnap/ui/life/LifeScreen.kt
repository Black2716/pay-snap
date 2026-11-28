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
 * 说明: 生活模块主页（看板式分区）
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.black2716.paysnap.ui.components.ConfirmDialog
import com.black2716.paysnap.ui.components.EmptyState
import com.black2716.paysnap.ui.components.GroupTitle
import com.black2716.paysnap.ui.components.TopBar
import com.black2716.paysnap.ui.theme.Amber
import com.black2716.paysnap.ui.theme.AmberSoft
import com.black2716.paysnap.ui.theme.Card
import com.black2716.paysnap.ui.theme.Danger
import com.black2716.paysnap.ui.theme.Ink
import com.black2716.paysnap.ui.theme.InkFaint
import com.black2716.paysnap.ui.theme.InkSoft
import com.black2716.paysnap.ui.theme.Paper

/**
 * 生活模块主页。
 *
 * 结构：快速添加栏 + 逾期 / 今日 / 待安排 / 已完成 四个分区。
 *
 * 为什么不按模板罗列：上一版是「六个模板卡片」，用户要挨个点开才知道今天该做什么。
 * 按时间紧迫度分区，打开就知道现在要做什么 —— 这是从 PalmNote 主页学到的关键一点。
 */
@Composable
fun LifeScreen(
    viewModel: LifeViewModel,
    onOpenRecord: (Long) -> Unit,
    onCreate: (Long) -> Unit,
    onOpenCalendar: () -> Unit = {},
    onOpenStats: () -> Unit = {},
    onOpenTemplates: () -> Unit = {}
) {
    val templates by viewModel.templates.collectAsStateWithLifecycle()
    val records by viewModel.records.collectAsStateWithLifecycle()

    var pendingDelete by remember { mutableStateOf<Long?>(null) }
    var showCompleted by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    // 正在快捷编辑的记录。null = 没开弹层。
    var quickEditRow by remember { mutableStateOf<BoardRow?>(null) }

    val board = remember(records, templates) {
        LifeBoardBuilder.build(
            records = records.map { it.record },
            templates = templates.map { it.template }
        )
    }

    // 快速添加默认落到「待办」模板；没有就落到第一个计划类模板
    val quickTemplate = templates.firstOrNull { it.template.name == "待办" }
        ?: templates.firstOrNull { it.template.category == "PLAN" }

    // 快速添加的「还缺哪些必填」提示要靠本页自己显示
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
        TopBar(title = "生活") {
            IconButton(onClick = onOpenCalendar, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Rounded.CalendarMonth, contentDescription = "日历", tint = InkSoft, modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onOpenTemplates, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Rounded.Tune, contentDescription = "模板管理", tint = InkSoft, modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onOpenStats, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Rounded.Insights, contentDescription = "统计", tint = InkSoft, modifier = Modifier.size(20.dp))
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
        ) {
            // ---------- 快速添加 ----------
            if (quickTemplate != null) {
                item(key = "quickadd") {
                    QuickAddBar(
                        onSubmit = { text ->
                            // 标题字段用 role 取，不能硬编码 "title"：
                            // 自建模板的字段 key 是生成的时间戳（f1699...），
                            // 写死 "title" 会让标题落在一个不存在的字段上，
                            // 记录存进去却看不见名字。
                            val titleKey = com.black2716.paysnap.life.LifeQuickAdd
                                .titleKey(quickTemplate.fields)
                            if (titleKey == null) {
                                viewModel.showMessage("这个模板没有字段，无法快速添加")
                            } else {
                                viewModel.createRecord(
                                    templateId = quickTemplate.template.id,
                                    values = mapOf(titleKey to text),
                                    occurredAt = System.currentTimeMillis()
                                )
                                // 快速添加只填了标题，其余必填项还空着。
                                // 静默存下去会产生"看起来记上了、实际缺数据"的记录，
                                // 所以明确告诉用户还差什么、去哪儿补。
                                val missing = com.black2716.paysnap.life.LifeQuickAdd
                                    .missingRequired(quickTemplate.fields, titleKey)
                                if (missing.isNotEmpty()) {
                                    viewModel.showMessage(
                                        "已记下，还缺：" + missing.joinToString("、") + "（点这条补上）"
                                    )
                                }
                            }
                        },
                        onExpand = { showPicker = true }
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }

            if (!board.hasAny) {
                item(key = "empty") {
                    EmptyState(
                        icon = Icons.Rounded.Add,
                        title = "还没有记录",
                        hint = "上面输入一句话就能记一条待办"
                    )
                }
            }

            // ---------- 逾期 ----------
            if (board.overdue.isNotEmpty()) {
                item { GroupTitle("已逾期 ${board.overdue.size}") }
                items(board.overdue, key = { "od-${it.record.id}" }) { row ->
                    BoardRowItem(
                        row = row,
                        canComplete = false,
                        onOpen = { onOpenRecord(row.record.id) },
                        onComplete = {},
                        onDelete = { pendingDelete = row.record.id },
                        onQuickEdit = if (canQuickEdit(templates, row.templateId)) {
                            { quickEditRow = row }
                        } else {
                            null
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }

            // ---------- 今天 ----------
            if (board.today.isNotEmpty()) {
                item { GroupTitle("今天 ${board.today.size}") }
                items(board.today, key = { "td-${it.record.id}" }) { row ->
                    BoardRowItem(
                        row = row,
                        canComplete = hasDoneField(templates, row.templateId),
                        onOpen = { onOpenRecord(row.record.id) },
                        onComplete = { toggle(row, templates, viewModel) },
                        onDelete = { pendingDelete = row.record.id },
                        onQuickEdit = if (canQuickEdit(templates, row.templateId)) {
                            { quickEditRow = row }
                        } else {
                            null
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }

            // ---------- 待安排 ----------
            if (board.unscheduled.isNotEmpty()) {
                item { GroupTitle("待安排 ${board.unscheduled.size}") }
                items(board.unscheduled, key = { "un-${it.record.id}" }) { row ->
                    BoardRowItem(
                        row = row,
                        canComplete = hasDoneField(templates, row.templateId),
                        onOpen = { onOpenRecord(row.record.id) },
                        onComplete = { toggle(row, templates, viewModel) },
                        onDelete = { pendingDelete = row.record.id },
                        onQuickEdit = if (canQuickEdit(templates, row.templateId)) {
                            { quickEditRow = row }
                        } else {
                            null
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }

            // ---------- 已完成（默认折叠） ----------
            if (board.completed.isNotEmpty()) {
                item(key = "completed-header") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showCompleted = !showCompleted }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "已完成 ${board.completed.size}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = InkSoft,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = if (showCompleted) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = InkFaint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                if (showCompleted) {
                    items(board.completed, key = { "cp-${it.record.id}" }) { row ->
                        BoardRowItem(
                            row = row,
                            canComplete = true,
                            onOpen = { onOpenRecord(row.record.id) },
                            onComplete = { toggle(row, templates, viewModel) },
                            onDelete = { pendingDelete = row.record.id },
                            onQuickEdit = if (canQuickEdit(templates, row.templateId)) {
                                { quickEditRow = row }
                            } else {
                                null
                            }
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }

            item { Spacer(Modifier.height(90.dp)) }
        }
    }

    quickEditRow?.let { row ->
        val tpl = templates.firstOrNull { it.template.id == row.templateId }
        if (tpl == null) {
            quickEditRow = null
        } else {
            LifeQuickEditSheet(
                templateName = row.templateName,
                fields = tpl.fields,
                values = com.black2716.paysnap.life.LifeFieldCodec
                    .decodeValues(row.record.values),
                onCommit = { key, value ->
                    // 每改一个键就写回一次：中途关掉弹层也不会白改。
                    // 业务时间保持原值，改内容不该改变「这是哪一天记的」。
                    viewModel.updateRecord(
                        record = row.record,
                        values = com.black2716.paysnap.life.LifeQuickEdit
                            .patch(com.black2716.paysnap.life.LifeFieldCodec
                                .decodeValues(row.record.values), key, value),
                        occurredAt = row.record.occurredAt
                    )
                    // 本地这行也要跟上，否则连续改两个字段时第二个会覆盖第一个
                    quickEditRow = row.copy(
                        record = row.record.copy(
                            values = com.black2716.paysnap.life.LifeFieldCodec.encodeValues(
                                com.black2716.paysnap.life.LifeQuickEdit.patch(
                                    com.black2716.paysnap.life.LifeFieldCodec
                                        .decodeValues(row.record.values), key, value
                                )
                            )
                        )
                    )
                },
                onDismiss = { quickEditRow = null },
                onOpenDetail = {
                    val id = row.record.id
                    quickEditRow = null
                    onOpenRecord(id)
                }
            )
        }
    }

    if (showPicker) {
        TemplatePickerSheet(
            templates = templates,
            onDismiss = { showPicker = false },
            onPick = { id ->
                showPicker = false
                onCreate(id)
            }
        )
    }

        // SnackbarHost 必须在 Box 作用域内才能用 Modifier.align
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }

    pendingDelete?.let { id ->
        ConfirmDialog(
            title = "删除这条记录？",
            text = "删除后无法恢复。",
            confirmText = "删除",
            danger = true,
            onDismiss = { pendingDelete = null },
            onConfirm = {
                viewModel.deleteRecord(id)
                pendingDelete = null
            }
        )
    }
}

/**
 * 这条记录有没有可快捷改的字段。
 *
 * 没有就不显示「改」按钮 —— 点进去发现弹层里空着，比没有入口更糟。
 */
private fun canQuickEdit(templates: List<LifeViewModel.TemplateUi>, templateId: Long): Boolean =
    templates.firstOrNull { it.template.id == templateId }
        ?.fields?.let { com.black2716.paysnap.life.LifeQuickEdit.editable(it).isNotEmpty() } == true

private fun hasDoneField(templates: List<LifeViewModel.TemplateUi>, templateId: Long): Boolean =
    templates.firstOrNull { it.template.id == templateId }
        ?.fields?.any { it.role == com.black2716.paysnap.life.LifeFieldRole.DONE } == true

private fun toggle(
    row: BoardRow,
    templates: List<LifeViewModel.TemplateUi>,
    viewModel: LifeViewModel
) {
    val fields = templates.firstOrNull { it.template.id == row.templateId }?.fields.orEmpty()
    viewModel.toggleDone(row.record, fields)
}

@Composable
private fun BoardRowItem(
    row: BoardRow,
    canComplete: Boolean,
    onOpen: () -> Unit,
    onComplete: () -> Unit,
    onDelete: () -> Unit,
    onQuickEdit: (() -> Unit)? = null
) {
    // trailing 只在真的有东西可改时才出现
    val quickEdit = onQuickEdit
    val overdue = row.dueDate != null &&
        row.dueDate.isBefore(java.time.LocalDate.now()) && !row.done
    LifeSwipeRow(
        canComplete = canComplete,
        onSwipeComplete = onComplete,
        onSwipeDelete = onDelete
    ) {
        LifeRecordCard(
            iconText = row.iconText,
            title = row.title,
            subtitle = row.subtitle,
            fields = row.cardFields,
            progress = row.progress,
            done = row.done,
            danger = overdue,
            onClick = onOpen,
            // 右侧「改」入口：只在这条记录的模板有可快捷改的字段时出现。
            // 没有入口比点进去发现空弹层好 —— 后者是在浪费用户一次点击。
            trailing = quickEdit?.let { tap ->
                {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(AmberSoft)
                            .clickable(onClick = tap)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("改", fontSize = 12.sp, color = Ink, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        )
    }
}

/** 快速添加栏：一行输入 + 回车即记。 */
@Composable
private fun QuickAddBar(onSubmit: (String) -> Unit, onExpand: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val submit: () -> Unit = {
        if (text.isNotBlank()) {
            onSubmit(text.trim())
            text = ""
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Card)
            .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.weight(1f)) {
            if (text.isEmpty()) {
                Text("记点什么…", fontSize = 13.sp, color = InkFaint)
            }
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, color = Ink),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit() }),
                modifier = Modifier.fillMaxWidth()
            )
        }
        IconButton(onClick = onExpand, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Rounded.Add, contentDescription = "选择类型", tint = InkSoft, modifier = Modifier.size(19.dp))
        }
        IconButton(
            onClick = submit,
            enabled = text.isNotBlank(),
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (text.isNotBlank()) Amber else AmberSoft)
        ) {
            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "记下", tint = Ink, modifier = Modifier.size(17.dp))
        }
    }
}

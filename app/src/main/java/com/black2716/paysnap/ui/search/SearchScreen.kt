/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: SearchScreen.kt
 * 说明: 流水搜索与筛选
 */

package com.black2716.paysnap.ui.search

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.black2716.paysnap.data.TxnKind
import com.black2716.paysnap.ui.AppViewModel
import com.black2716.paysnap.ui.SearchRange
import com.black2716.paysnap.ui.TxnUi
import com.black2716.paysnap.ui.components.AmountText
import com.black2716.paysnap.ui.components.CategoryAvatar
import com.black2716.paysnap.ui.components.EmptyState
import com.black2716.paysnap.ui.components.TopBar
import com.black2716.paysnap.ui.theme.Amber
import com.black2716.paysnap.ui.theme.AmberDeep
import com.black2716.paysnap.ui.theme.AmberSoft
import com.black2716.paysnap.ui.theme.Card
import com.black2716.paysnap.ui.theme.Ink
import com.black2716.paysnap.ui.theme.InkFaint
import com.black2716.paysnap.ui.theme.InkSoft
import com.black2716.paysnap.ui.theme.Income
import com.black2716.paysnap.ui.theme.Line
import com.black2716.paysnap.ui.theme.categoryColor
import com.black2716.paysnap.util.Dates
import com.black2716.paysnap.util.Money
import java.time.LocalDate

/**
 * 流水搜索。
 *
 * 关键字匹配备注、对方名称与金额文本（见 Dao 的 search）——用户找一笔账时
 * 可能记得「星巴克」，也可能只记得「38」，两种都要能搜到。
 *
 * 结果里顶栏的下载按钮按**当前条件**导出，所以「筛出来 → 导出来」是一条直线，
 * 不需要再去别处重新选一遍范围。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    viewModel: AppViewModel,
    onEditTxn: (Long) -> Unit,
    onBack: () -> Unit
) {
    val query by viewModel.searchQuery.collectAsStateWithLifecycle()
    val results by viewModel.searchResults.collectAsStateWithLifecycle()
    val accounts by viewModel.accountsUi.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var showAccountSheet by remember { mutableStateOf(false) }
    var showCategorySheet by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        TopBar(title = "搜索", onBack = onBack) {
            IconButton(
                onClick = {
                    viewModel.exportCsv(context, query) { file ->
                        if (file != null) {
                            runCatching {
                                context.startActivity(
                                    com.black2716.paysnap.export.TxnExporter.shareIntent(context, file)
                                )
                            }.onFailure {
                                viewModel.showMessage("没有可分享的应用")
                            }
                        }
                    }
                },
                enabled = results.isNotEmpty()
            ) {
                Icon(
                    Icons.Rounded.FileDownload,
                    contentDescription = "导出当前结果",
                    tint = if (results.isEmpty()) InkFaint else InkSoft
                )
            }
        }

        OutlinedTextField(
            value = query.keyword,
            onValueChange = viewModel::setSearchKeyword,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            placeholder = { Text("备注 / 对方 / 金额", color = InkFaint, fontSize = 14.sp) },
            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = InkFaint) },
            trailingIcon = {
                if (query.keyword.isNotEmpty()) {
                    IconButton(onClick = { viewModel.setSearchKeyword("") }) {
                        Icon(Icons.Rounded.Close, "清空", tint = InkFaint, modifier = Modifier.size(18.dp))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Amber,
                unfocusedBorderColor = Line,
                cursorColor = Amber
            )
        )

        Spacer(Modifier.height(10.dp))

        ChipRow {
            SearchRange.entries.forEach { range ->
                FilterPill(
                    label = range.label,
                    selected = query.range == range,
                    onClick = { viewModel.setSearchRange(range) }
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        ChipRow {
            FilterPill(
                label = "全部",
                selected = query.kind == null,
                onClick = { viewModel.setSearchKind(null) }
            )
            FilterPill(
                label = "支出",
                selected = query.kind == TxnKind.EXPENSE,
                onClick = { viewModel.setSearchKind(TxnKind.EXPENSE) }
            )
            FilterPill(
                label = "收入",
                selected = query.kind == TxnKind.INCOME,
                onClick = { viewModel.setSearchKind(TxnKind.INCOME) }
            )
            FilterPill(
                label = accounts.firstOrNull { it.account.id == query.accountId }?.account?.name ?: "账户",
                selected = query.accountId != null,
                onClick = { showAccountSheet = true }
            )
            FilterPill(
                label = categories.firstOrNull { it.id == query.categoryId }?.name ?: "分类",
                selected = query.categoryId != null,
                onClick = { showCategorySheet = true }
            )
        }

        Spacer(Modifier.height(4.dp))

        if (results.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.SearchOff,
                title = "没有匹配的流水",
                hint = if (query.isEmptyFilter) "换个关键字，或放宽时间范围" else "试试去掉一两个筛选条件"
            )
        } else {
            val totalExpense = results.filter { it.txn.kind == TxnKind.EXPENSE }.sumOf { it.txn.amount }
            val totalIncome = results.filter { it.txn.kind == TxnKind.INCOME }.sumOf { it.txn.amount }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${results.size} 条",
                    fontSize = 12.sp,
                    color = InkSoft,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.weight(1f))
                Text("支出 ${Money.format(totalExpense)}", fontSize = 11.sp, color = InkFaint)
                Spacer(Modifier.width(10.dp))
                Text("收入 ${Money.format(totalIncome)}", fontSize = 11.sp, color = InkFaint)
            }

            LazyColumn(contentPadding = PaddingValues(bottom = 28.dp)) {
                val grouped = results.groupBy { Dates.toLocalDate(it.txn.time) }
                grouped.forEach { (date, list) ->
                    item(key = "h-$date") { DateHeader(date, list) }
                    items(list, key = { "t-${it.txn.id}" }) { item ->
                        ResultRow(item) { onEditTxn(item.txn.id) }
                    }
                }
            }
        }
    }

    if (showAccountSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAccountSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Card
        ) {
            SheetTitle("按账户筛选")
            SheetOption("不限账户", query.accountId == null) {
                viewModel.setSearchAccount(null)
                showAccountSheet = false
            }
            accounts.forEach { item ->
                SheetOption(item.account.name, query.accountId == item.account.id) {
                    viewModel.setSearchAccount(item.account.id)
                    showAccountSheet = false
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showCategorySheet) {
        ModalBottomSheet(
            onDismissRequest = { showCategorySheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Card
        ) {
            SheetTitle("按分类筛选")
            SheetOption("不限分类", query.categoryId == null) {
                viewModel.setSearchCategory(null)
                showCategorySheet = false
            }
            categories.forEach { c ->
                SheetOption(c.name, query.categoryId == c.id) {
                    viewModel.setSearchCategory(c.id)
                    showCategorySheet = false
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) { content() }
}

/**
 * 筛选胶囊。
 *
 * 不用 Material 的 FilterChip：它自带勾选图标与间距，在这里会把一排五个条件挤成两行，
 * 而这里只需要「选中 = 琥珀底」这一层信息。
 */
@Composable
private fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        fontSize = 12.sp,
        color = if (selected) Ink else InkSoft,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) AmberSoft else Card)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    )
}

@Composable
private fun DateHeader(date: LocalDate, items: List<TxnUi>) {
    val expense = items.filter { it.txn.kind == TxnKind.EXPENSE }.sumOf { it.txn.amount }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = Dates.dayLabel(date),
            fontSize = 12.sp,
            color = InkSoft,
            fontWeight = FontWeight.Medium
        )
        Spacer(Modifier.weight(1f))
        if (expense > 0) {
            Text("支出 ${Money.format(expense)}", fontSize = 11.sp, color = InkFaint)
        }
    }
}

@Composable
private fun ResultRow(item: TxnUi, onClick: () -> Unit) {
    val txn = item.txn
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (txn.kind == TxnKind.TRANSFER) {
            val color = categoryColor(6)
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center
            ) {
                Text("转", color = color, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        } else {
            CategoryAvatar(
                iconKey = item.category?.iconKey ?: "more",
                colorIndex = item.category?.colorIndex ?: 14,
                size = 40.dp
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = when {
                    txn.kind == TxnKind.TRANSFER -> "转账"
                    item.category != null -> item.category.name
                    txn.counterparty.isNotBlank() -> txn.counterparty
                    else -> "未分类"
                },
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(
                // listOfNotNull：账户名可能为 null，listOf 会推出 List<String?>，isNotBlank 就没法调了。
                text = listOfNotNull(
                    Dates.timeLabel(txn.time),
                    txn.note.ifBlank { txn.counterparty }.ifBlank { null },
                    item.account?.name
                ).joinToString(" · "),
                fontSize = 11.sp,
                color = InkFaint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        AmountText(
            text = when (txn.kind) {
                TxnKind.EXPENSE -> "-" + Money.format(txn.amount)
                TxnKind.INCOME -> "+" + Money.format(txn.amount)
                TxnKind.TRANSFER -> Money.format(txn.amount)
            },
            color = if (txn.kind == TxnKind.INCOME) Income else Ink
        )
    }
}

@Composable
private fun SheetTitle(text: String) {
    Text(
        text = text,
        style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
        color = Ink,
        modifier = Modifier.padding(start = 24.dp, top = 8.dp, bottom = 10.dp)
    )
}

@Composable
private fun SheetOption(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            fontSize = 15.sp,
            color = if (selected) AmberDeep else Ink,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Text("当前", fontSize = 11.sp, color = AmberDeep)
        }
    }
}

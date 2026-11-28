/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: RecycledScreen.kt
 * 说明: 账目回收站
 */

package com.black2716.paysnap.ui.recycle

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.black2716.paysnap.data.TxnKind
import com.black2716.paysnap.ui.AppViewModel
import com.black2716.paysnap.ui.TxnUi
import com.black2716.paysnap.ui.components.AmountText
import com.black2716.paysnap.ui.components.AppCard
import com.black2716.paysnap.ui.components.ConfirmDialog
import com.black2716.paysnap.ui.components.EmptyState
import com.black2716.paysnap.ui.components.TopBar
import com.black2716.paysnap.ui.theme.Danger
import com.black2716.paysnap.ui.theme.Ink
import com.black2716.paysnap.ui.theme.InkFaint
import com.black2716.paysnap.ui.theme.InkSoft
import com.black2716.paysnap.ui.theme.Income
import com.black2716.paysnap.ui.theme.categoryColor
import com.black2716.paysnap.util.Dates
import com.black2716.paysnap.util.Money

/**
 * 回收站。
 *
 * 记账里删除绝大多数是手滑（左右滑一下就没了），所以删除一律先进这里。
 * 每一行都有「恢复」和「永久删除」两个动作 —— 不给「撤销」按钮：
 * 撤销是一次性的、几秒后就消失，而这条记录可能几天后才想起来要用。
 */
@Composable
fun RecycledScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    val items by viewModel.recycled.collectAsStateWithLifecycle()
    var pendingPurge by remember { mutableStateOf<TxnUi?>(null) }
    var confirmClearAll by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        TopBar(
            title = if (items.isEmpty()) "回收站" else "回收站 · ${items.size}",
            onBack = onBack
        ) {
            if (items.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { confirmClearAll = true }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.DeleteSweep,
                        contentDescription = null,
                        tint = Danger,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("清空", fontSize = 13.sp, color = Danger, fontWeight = FontWeight.Medium)
                }
            }
        }

        if (items.isEmpty()) {
            EmptyState(
                icon = Icons.Rounded.DeleteForever,
                title = "回收站是空的",
                hint = "删除的流水会先放到这里，随时能恢复"
            )
            return@Column
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)
        ) {
            items(items, key = { it.txn.id }) { item ->
                RecycledCard(
                    item = item,
                    onRestore = { viewModel.restoreTxn(item.txn.id) },
                    onPurge = { pendingPurge = item }
                )
                Spacer(Modifier.height(10.dp))
            }
            item(key = "footer") {
                Text(
                    text = "这里的流水不参与统计、图表和账户余额；恢复后立刻回来。",
                    fontSize = 11.sp,
                    color = InkFaint,
                    modifier = Modifier.padding(top = 8.dp, bottom = 24.dp)
                )
            }
        }
    }

    pendingPurge?.let { target ->
        ConfirmDialog(
            title = "永久删除这条？",
            text = "彻底删掉，之后无法恢复。",
            confirmText = "永久删除",
            danger = true,
            onDismiss = { pendingPurge = null },
            onConfirm = { viewModel.purgeTxn(target.txn.id) }
        )
    }

    if (confirmClearAll) {
        ConfirmDialog(
            title = "清空回收站？",
            text = "这 ${items.size} 条流水会被彻底删除，无法恢复。",
            confirmText = "清空",
            danger = true,
            onDismiss = { confirmClearAll = false },
            onConfirm = { viewModel.purgeAllRecycled() }
        )
    }
}

@Composable
private fun RecycledCard(item: TxnUi, onRestore: () -> Unit, onPurge: () -> Unit) {
    val txn = item.txn
    AppCard {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val color = when {
                    txn.kind == TxnKind.TRANSFER -> categoryColor(6)
                    item.category != null -> categoryColor(item.category.colorIndex)
                    else -> categoryColor(14)
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(color.copy(alpha = 0.13f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (txn.kind == TxnKind.TRANSFER) "转"
                        else (item.category?.name ?: "账").take(1),
                        color = color,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(Modifier.width(10.dp))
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
                        text = listOf(
                            Dates.relativeDateLabel(txn.time),
                            txn.note.takeIf { it.isNotBlank() } ?: txn.counterparty,
                            item.account?.name
                        ).filterNotNull().filter { it.isNotBlank() }.joinToString(" · "),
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

            Spacer(Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                txn.deletedAt?.let { at ->
                    Text(
                        text = "删除于 ${Dates.relativeDateLabel(at)} ${Dates.timeLabel(at)}",
                        fontSize = 11.sp,
                        color = InkFaint,
                        modifier = Modifier.weight(1f)
                    )
                }
                ActionChip(
                    icon = Icons.Rounded.Restore,
                    label = "恢复",
                    tint = InkSoft,
                    onClick = onRestore
                )
                Spacer(Modifier.width(8.dp))
                ActionChip(
                    icon = Icons.Rounded.DeleteForever,
                    label = "永久删除",
                    tint = Danger,
                    onClick = onPurge
                )
            }
        }
    }
}

@Composable
private fun ActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(tint.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, fontSize = 12.sp, color = tint, fontWeight = FontWeight.Medium)
    }
}

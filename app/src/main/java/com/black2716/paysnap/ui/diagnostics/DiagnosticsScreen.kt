/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: DiagnosticsScreen.kt
 * 说明: 未识别支付通知诊断页
 */

package com.black2716.paysnap.ui.diagnostics

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SearchOff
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.black2716.paysnap.PaysnapApp
import com.black2716.paysnap.notify.TraceEvent
import com.black2716.paysnap.notify.TraceStage
import com.black2716.paysnap.notify.UnrecognizedNotice
import com.black2716.paysnap.ui.components.AppCard
import com.black2716.paysnap.ui.components.ConfirmDialog
import com.black2716.paysnap.ui.components.EmptyState
import com.black2716.paysnap.ui.components.TopBar
import com.black2716.paysnap.ui.theme.AmberDeep
import com.black2716.paysnap.ui.theme.Card
import com.black2716.paysnap.ui.theme.AmberSoft
import com.black2716.paysnap.ui.theme.Ink
import com.black2716.paysnap.ui.theme.InkFaint
import com.black2716.paysnap.ui.theme.InkSoft
import com.black2716.paysnap.util.Dates
import java.time.format.DateTimeFormatter

/**
 * 未识别支付通知诊断页。
 *
 * 存在的理由：通知解析靠关键词反推，官方改一次文案就会漏记，而且不会报任何错。
 * 这个页面把「看着像支付、但没解析出来」的通知原文原样陈列，
 * 让用户能把真实文案发出来，据此调规则，而不是靠开发者猜。
 */
@Composable
fun DiagnosticsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as? PaysnapApp)?.container
    val store = container?.unrecognizedNotices
    val trace = container?.trace
    // 读取必须在后台线程完成。
    // 早期版本在 remember 里直接 all()（同步读 SharedPreferences + 解析 JSON，最多 200 条），
    // 首次进入页面即阻塞主线程，实测触发 ANR。
    var notices by remember { mutableStateOf<List<UnrecognizedNotice>>(emptyList()) }
    var events by remember { mutableStateOf<List<TraceEvent>>(emptyList()) }
    var tab by remember { mutableStateOf(0) }
    var reloadKey by remember { mutableStateOf(0) }

    LaunchedEffect(reloadKey) {
        val pair = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            store?.all().orEmpty() to trace?.all().orEmpty()
        }
        notices = pair.first
        events = pair.second
    }
    var expanded by remember { mutableStateOf<String?>(null) }
    var showClear by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        TopBar(
            title = "未识别通知",
            onBack = onBack,
            actions = {
                if (notices.isNotEmpty()) {
                    Text(
                        text = "清空",
                        fontSize = 13.sp,
                        color = InkSoft,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showClear = true }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        )

        // 两个页签：链路追踪（排查「为什么没弹」）/ 未识别（排查「为什么没记上」）
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TabChip("链路追踪 ${events.size}", tab == 0) { tab = 0; reloadKey++ }
            TabChip("未识别 ${notices.size}", tab == 1) { tab = 1; reloadKey++ }
        }

        if (tab == 0) {
            TraceList(events, onClear = {
                trace?.clear()
                events = emptyList()
                reloadKey++
            })
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp)
        ) {
            item {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(AmberSoft)
                        .padding(14.dp)
                ) {
                    Text(
                        text = "这里记录看着像付款、但没能自动识别出金额的通知。若某家 App 的通知原文里根本没有金额，就无法自动记账 —— 这类建议改用银行短信，短信里始终带金额。",
                        fontSize = 11.sp,
                        color = InkSoft,
                        lineHeight = 17.sp
                    )
                }
                Spacer(Modifier.height(12.dp))
            }

            if (notices.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Rounded.SearchOff,
                        title = "没有未识别的通知",
                        hint = "说明当前支付通知都被正确识别了"
                    )
                }
            } else {
                items(notices, key = { it.time.toString() + it.packageName }) { notice ->
                    NoticeCard(
                        notice = notice,
                        expanded = expanded == notice.key(),
                        onToggle = {
                            expanded = if (expanded == notice.key()) null else notice.key()
                        },
                        onCopy = { copyToClipboard(context, notice) }
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }

    if (showClear) {
        ConfirmDialog(
            title = "清空全部记录？",
            text = "只清空诊断记录，不影响任何账目。",
            confirmText = "清空",
            danger = true,
            onDismiss = { showClear = false },
            onConfirm = {
                store?.clear()
                notices = emptyList()
                expanded = null
            }
        )
    }
}

/**
 * 链路追踪列表。
 *
 * 按时间倒序展示「送达 → 解析 → 入账 → 弹窗 → 跳转」每一阶段，
 * 用户不用电脑就能看到卡在哪一步。
 */
@Composable
private fun TraceList(events: List<TraceEvent>, onClear: () -> Unit) {
    if (events.isEmpty()) {
        Column(Modifier.fillMaxSize()) {
            EmptyState(
                icon = Icons.Rounded.SearchOff,
                title = "还没有链路记录",
                hint = "收到支付或退款通知后，这里会出现每一步的处理结果"
            )
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.End
        ) {
            Text(
                text = "清空",
                fontSize = 12.sp,
                color = AmberDeep,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onClear)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp)
        ) {
            events.forEachIndexed { index, event ->
                item(key = "trace-" + index + "-" + event.time) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = stageTime(event.time),
                            fontSize = 11.sp,
                            color = InkFaint,
                            modifier = Modifier.width(56.dp)
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = event.stage.label,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = when (stageTone(event.stage)) {
                                    StageTone.GOOD -> AmberDeep
                                    StageTone.WARN -> Ink
                                    StageTone.NEUTRAL -> InkSoft
                                }
                            )
                            Text(
                                text = event.detail,
                                fontSize = 11.sp,
                                color = InkSoft,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun stageTime(millis: Long): String =
    java.time.Instant.ofEpochMilli(millis)
        .atZone(java.time.ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss"))

/**
 * 阶段 → 强调等级。
 *
 * 返回枚举而不是 Color：项目的主题色（Ink/AmberDeep 等）是 @Composable getter，
 * 在普通函数里调用会编译失败。让调用点（@Composable 作用域内）去做映射，
 * 既避免了这个限制，也让配色逻辑留在 UI 层。
 */
private enum class StageTone { GOOD, WARN, NEUTRAL }

private fun stageTone(stage: TraceStage): StageTone = when (stage) {
    TraceStage.OVERLAY_SHOWN, TraceStage.NAV_DONE, TraceStage.INGESTED -> StageTone.GOOD
    TraceStage.POPUP_FAILED, TraceStage.OVERLAY_FAILED, TraceStage.NAV_FAILED,
    TraceStage.SOURCE_REJECTED, TraceStage.PARSE_FAILED -> StageTone.WARN
    else -> StageTone.NEUTRAL
}

@Composable
private fun TabChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = text,
        fontSize = 12.sp,
        color = if (selected) Ink else InkSoft,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) AmberSoft else Card)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    )
}

private fun UnrecognizedNotice.key(): String = time.toString() + packageName + title

@Composable
private fun NoticeCard(
    notice: UnrecognizedNotice,
    expanded: Boolean,
    onToggle: () -> Unit,
    onCopy: () -> Unit
) {
    AppCard(modifier = Modifier.clickable(onClick = onToggle)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = packageLabel(notice.packageName),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AmberDeep
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = Dates.toLocalDateTime(notice.time)
                        .format(DateTimeFormatter.ofPattern("MM-dd HH:mm")),
                    fontSize = 11.sp,
                    color = InkFaint
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(text = notice.reason, fontSize = 12.sp, color = InkSoft)
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (expanded) notice.text else notice.text.take(60) + "…",
                fontSize = 12.sp,
                color = Ink,
                lineHeight = 18.sp
            )
            if (expanded) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ListAction("复制原文", onCopy)
                    ListAction("收起", onToggle)
                }
            }
        }
    }
}

@Composable
private fun ListAction(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        fontSize = 12.sp,
        color = AmberDeep,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(AmberSoft)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    )
}

private fun packageLabel(packageName: String): String = when (packageName) {
    "com.tencent.mm" -> "微信"
    "com.eg.android.AlipayGphone" -> "支付宝"
    "com.unionpay" -> "云闪付"
    else -> packageName
}

private fun copyToClipboard(context: Context, notice: UnrecognizedNotice) {
    val payload = "来源: " + packageLabel(notice.packageName) +
        "\n时间: " + Dates.toLocalDateTime(notice.time) +
        "\n原因: " + notice.reason +
        "\n标题: " + notice.title +
        "\n正文: " + notice.text
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    manager?.setPrimaryClip(ClipData.newPlainText("轻账通知诊断", payload))
}

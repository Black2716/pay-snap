/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: InstantPopupCard.kt
 * 说明: 悬浮窗里的确认卡片
 */

package com.black2716.paysnap.overlay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.black2716.paysnap.ui.theme.Amber
import com.black2716.paysnap.ui.theme.AmberDeep
import com.black2716.paysnap.ui.theme.Card
import com.black2716.paysnap.ui.theme.Danger
import com.black2716.paysnap.ui.theme.Income
import com.black2716.paysnap.ui.theme.Ink
import com.black2716.paysnap.ui.theme.InkFaint
import com.black2716.paysnap.ui.theme.InkSoft
import com.black2716.paysnap.ui.theme.Line
import com.black2716.paysnap.util.Money

/**
 * 悬浮窗确认卡片。
 *
 * 设计取舍：
 * - 背景半透明遮罩，让用户一眼看出这是浮在最上层的临时界面；
 * - 只给三个动作，不做分类选择 —— 选分类需要看图表和键盘，不适合在悬浮窗里完成；
 * - 金额数字最大，这是用户唯一需要核对的信息。
 */
@Composable
fun InstantPopupCard(
    amountCents: Long,
    isIncome: Boolean,
    counterparty: String,
    accountName: String,
    onConfirm: () -> Unit,
    onEdit: () -> Unit,
    onDismiss: () -> Unit
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.32f))
            // 点遮罩空白处等同于「先不管」，记录仍在收件箱
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn() + slideInVertically { it / 6 }
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 32.dp)
                    .fillMaxWidth()
                    .shadow(24.dp, RoundedCornerShape(24.dp))
                    .clip(RoundedCornerShape(24.dp))
                    .background(Card)
                    // 卡片本身必须消费掉点击，否则会穿透到外层遮罩触发 onDismiss。
                    // 注意不能用 clickable(enabled = false)：那只是禁用该修饰符，
                    // 并不会生成一个消费事件的节点，点击照样穿透。
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(22.dp)
            ) {
                Text(
                    text = if (isIncome) "收到一笔" else "支出了一笔",
                    fontSize = 13.sp,
                    color = InkSoft
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = (if (isIncome) "+" else "-") + "¥" + Money.format(amountCents),
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isIncome) Income else Ink
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = buildString {
                        if (counterparty.isNotBlank()) append(counterparty)
                        if (accountName.isNotBlank()) {
                            if (isNotEmpty()) append(" · ")
                            append(accountName)
                        }
                        if (isEmpty()) append("未识别商户")
                    },
                    fontSize = 13.sp,
                    color = InkFaint,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PopupAction(
                        text = "记下",
                        background = Amber,
                        contentColor = Ink,
                        weight = 1f,
                        onClick = onConfirm
                    )
                    PopupAction(
                        text = "改一下",
                        background = Line,
                        contentColor = Ink,
                        weight = 1f,
                        onClick = onEdit
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "先不管",
                    fontSize = 12.sp,
                    color = InkFaint,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }
    }
}

/**
 * 卡片底部的一个动作按钮。
 *
 * 声明成 RowScope 扩展是必须的：weight 只在 Row 的作用域里存在，
 * 普通 @Composable 拿不到它。
 */
@Composable
private fun RowScope.PopupAction(
    text: String,
    background: Color,
    contentColor: Color,
    weight: Float,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .weight(weight)
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = contentColor)
    }
}

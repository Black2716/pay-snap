/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeSwipeRow.kt
 * 说明: 生活记录的可滑动行
 */

package com.black2716.paysnap.ui.life

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.black2716.paysnap.ui.theme.Danger
import com.black2716.paysnap.ui.theme.Ink
import com.black2716.paysnap.ui.theme.Income
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline

/**
 * 可滑动的生活记录行。
 *
 * 两个方向：
 * - **左滑（EndToStart）** = 删除，只弹确认，不直接删 —— 生活模块没有回收站；
 * - **右滑（StartToEnd）** = 切换完成状态，低风险所以不确认。
 *
 * 两向操作都返回 false 让行**自动弹回原位**：记录不该真的被"滑走消失"，
 * 那会让用户误以为已删/已完成而丢失上下文。弹回 + 弹窗（或立即生效）更清楚。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LifeSwipeRow(
    canComplete: Boolean,
    onSwipeComplete: () -> Unit,
    onSwipeDelete: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.EndToStart -> onSwipeDelete()
                SwipeToDismissBoxValue.StartToEnd -> if (canComplete) onSwipeComplete() else Unit
                SwipeToDismissBoxValue.Settled -> Unit
            }
            false // 永远弹回
        }
    )

    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        enableDismissFromStartToEnd = canComplete,
        enableDismissFromEndToStart = true,
        backgroundContent = {
            val isDelete = state.dismissDirection == SwipeToDismissBoxValue.EndToStart
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (isDelete) Danger else Income)
                    .padding(horizontal = 20.dp),
                contentAlignment = if (isDelete) Alignment.CenterEnd else Alignment.CenterStart
            ) {
                Icon(
                    imageVector = if (isDelete) Icons.Rounded.DeleteOutline else Icons.Rounded.Check,
                    contentDescription = null,
                    tint = Ink
                )
            }
        },
        content = { content() }
    )
}

/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeRecordCard.kt
 * 说明: 生活记录卡片
 */

package com.black2716.paysnap.ui.life

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.black2716.paysnap.ui.theme.Amber
import com.black2716.paysnap.ui.theme.AmberDeep
import com.black2716.paysnap.ui.theme.AmberSoft
import com.black2716.paysnap.ui.theme.Ink
import com.black2716.paysnap.ui.theme.InkFaint
import com.black2716.paysnap.ui.theme.InkSoft
import com.black2716.paysnap.ui.theme.Line

/**
 * 记录卡片。
 *
 * 结构参考 PalmNote 的 LifeRecordCard（GPLv3，仅参考结构，代码独立实现）：
 * 左侧图标底 + 主标题 + 副标题 + 多字段行 + 进度条 + 完成态划线。
 *
 * 与它不同的地方：颜色不按模板随机分配，统一用本 App 的金橙系，
 * 靠图标形状和文字区分类型 —— 六种模板用六种颜色会变成调色板。
 */
@Composable
fun LifeRecordCard(
    iconText: String,
    title: String,
    subtitle: String? = null,
    fields: List<Pair<String, String>> = emptyList(),
    progress: Float? = null,
    done: Boolean = false,
    danger: Boolean = false,
    onClick: (() -> Unit)? = null,
    /** 右侧附加操作（内联快捷编辑入口）。默认没有，日历页这类调用处不用改。 */
    trailing: (@Composable () -> Unit)? = null
) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(com.black2716.paysnap.ui.theme.Card)
            .then(
                if (onClick != null) Modifier.clickableCompat(onClick) else Modifier
            )
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (done) Line.copy(alpha = 0.35f) else AmberSoft),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = iconText,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (done) InkFaint else AmberDeep
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title.ifBlank { "未命名" },
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (done) InkFaint else Ink,
                textDecoration = if (done) TextDecoration.LineThrough else null,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = if (danger) com.black2716.paysnap.ui.theme.Danger else InkSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (fields.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = fields.joinToString("  ·  ") { "${it.first} ${it.second}" },
                    fontSize = 12.sp,
                    color = InkFaint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (progress != null) {
                Spacer(Modifier.height(7.dp))
                LifeTrackBar(fraction = progress, done = done)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

/**
 * 细轨进度条。
 *
 * 只做这一种形态：PalmNote 有 7 种进度环（厚胶囊/分段环/珠环…），
 * 那是它整套设计语言的一部分。本 App 是「米白 + 金橙」的极简风，
 * 七种环会立刻变成杂乱，一种细轨就够表达进度。
 */
@Composable
fun LifeTrackBar(
    fraction: Float,
    done: Boolean = false,
    modifier: Modifier = Modifier
) {
    val clamped = fraction.coerceIn(0f, 1f)
    Box(
        modifier
            .fillMaxWidth()
            .height(5.dp)
            .clip(CircleShape)
            .background(Line.copy(alpha = 0.4f))
    ) {
        Box(
            Modifier
                .fillMaxWidth(clamped)
                .height(5.dp)
                .clip(CircleShape)
                .background(if (done) InkFaint else Amber)
        )
    }
}

/** 卡片点击。抽成扩展是为了让上面的调用处读起来短一些。 */
private fun Modifier.clickableCompat(onClick: () -> Unit): Modifier = clickable(onClick = onClick)

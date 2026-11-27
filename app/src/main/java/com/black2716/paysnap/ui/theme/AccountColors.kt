/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-10-31
 * 协议: Apache License 2.0
 *
 * 文件: AccountColors.kt
 * 说明: 账户类型配色
 */

package com.black2716.paysnap.ui.theme

import androidx.compose.ui.graphics.Color
import com.black2716.paysnap.data.AccountType

/**
 * 账户类型 → 主色。
 *
 * 原实现写在 `AccountAvatar` 里，用 `when (type) { "ALIPAY" -> ... }` 拿字符串比对，
 * 调用方还必须传 `.type.name`。字符串写错不会编译报错，只会静默退化成 OTHER 的紫色。
 * 改成吃枚举后，新增账户类型时编译器会在 `when` 上提示遗漏分支。
 *
 * 颜色值与原实现逐字一致，界面观感不变。
 */
fun accountTypeColor(type: AccountType): Color = when (type) {
    AccountType.ALIPAY -> Color(0xFF3D8BFD)
    AccountType.WECHAT -> Color(0xFF2FBF71)
    // 云闪付品牌红，与支付宝蓝、微信绿区分度足够
    AccountType.UNIONPAY -> Color(0xFFE4362D)
    AccountType.BANK -> Color(0xFFD9A441)
    AccountType.CASH -> Color(0xFF8C9BB0)
    AccountType.OTHER -> Color(0xFF9C88F0)
}

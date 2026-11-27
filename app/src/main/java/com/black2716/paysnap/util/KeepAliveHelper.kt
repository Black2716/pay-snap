/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: KeepAliveHelper.kt
 * 说明: 后台保活状态检测与跳转
 */

package com.black2716.paysnap.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

/**
 * 后台运行限制的检测与引导。
 *
 * 为什么需要它：Android 的「通知监听」并不保证实时。
 * 国产 ROM（MIUI/ColorOS/EMUI）会在后台冻结应用，
 * 系统通知会积压在队列里，直到用户打开 App 才一次性投递 ——
 * 表现就是「支付时没弹窗，打开 App 才弹」。
 *
 * 这不是代码能绕过的限制，只能引导用户把应用加入白名单。
 */
object KeepAliveHelper {

    /** 是否已被系统加入电池优化白名单（即允许后台自由运行）。 */
    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    /**
     * 打开系统的「电池优化」设置页。
     *
     * 优先用 ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS 直接弹授权框；
     * 该 Intent 在部分 ROM 上被禁用，失败则退到应用详情页。
     */
    fun requestIgnoreBatteryOptimizations(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:" + context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(direct) }.isSuccess) return
        }
        openAppDetails(context)
    }

    /** 打开应用详情页（多数 ROM 的「自启动/后台弹出」开关在这里附近）。 */
    fun openAppDetails(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:" + context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    /**
     * 打开系统的「通知设置」页。
     *
     * 用于用户之前手动关掉过本应用通知的情况 —— 运行时权限申请只能处理
     * 「从未授权」，已明确拒绝时必须走系统设置。
     */
    fun openNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(intent) }.isFailure) {
            openAppDetails(context)
        }
    }

    /**
     * 是否运行在已知需要额外保活设置的国产 ROM 上。
     *
     * 只用于决定是否在设置页显示「可能需要额外设置」的提示，
     * 不做任何自动跳转 —— 未经用户同意跳系统设置很打扰。
     */
    fun isRestrictiveRom(): Boolean {
        val brand = (Build.BRAND + " " + Build.MANUFACTURER).lowercase()
        return listOf("xiaomi", "redmi", "mi", "oppo", "realme", "vivo", "huawei", "honor", "oneplus")
            .any { brand.contains(it) }
    }
}

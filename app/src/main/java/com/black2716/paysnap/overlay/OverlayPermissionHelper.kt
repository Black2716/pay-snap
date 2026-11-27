/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: OverlayPermissionHelper.kt
 * 说明: 悬浮窗权限检测与跳转
 */

package com.black2716.paysnap.overlay

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/**
 * 悬浮窗权限（SYSTEM_ALERT_WINDOW）。
 *
 * 这个权限不能通过运行时弹窗申请，只能跳系统设置页由用户手动打开，
 * 而且 `Settings.canDrawOverlays` 才是唯一可信的判定方式 —— 不要缓存结果，
 * 用户可以随时在系统设置里关掉。
 */
object OverlayPermissionHelper {

    fun canDrawOverlays(context: Context): Boolean =
        Settings.canDrawOverlays(context)

    /**
     * 跳转到本应用的悬浮窗授权页。
     *
     * 个别定制系统（部分国产 ROM）会缺少该设置页，此时退回到应用详情页，
     * 至少让用户能走到权限列表。
     */
    fun requestOverlayPermission(context: Context) {
        val overlayIntent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:" + context.packageName)
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

        try {
            context.startActivity(overlayIntent)
        } catch (_: ActivityNotFoundException) {
            val detailsIntent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + context.packageName)
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            runCatching { context.startActivity(detailsIntent) }
        }
    }
}

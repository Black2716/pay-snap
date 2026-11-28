/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: BootReceiver.kt
 * 说明: 开机后重新排上生活提醒的闹钟
 */

package com.black2716.paysnap.life

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.black2716.paysnap.PaysnapApp

/**
 * 开机重排闹钟。
 *
 * AlarmManager 的闹钟不持久化：关机、重启、系统清理都会丢。
 * 这是「设了提醒却一次都没响」最常见的原因 —— 用户装完设好，
 * 隔天手机重启，之后再也收不到。
 *
 * 只在开关打开时排，不做任何别的判断：判断逻辑在接收器里，
 * 这里多算一遍只会多一处可能不一致的地方。
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val app = context.applicationContext as? PaysnapApp ?: return
        if (!app.container.settings.lifeReminderEnabled) return
        LifeReminderScheduler.schedule(context)
    }
}

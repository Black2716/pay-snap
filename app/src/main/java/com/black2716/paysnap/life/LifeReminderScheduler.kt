/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeReminderScheduler.kt
 * 说明: 每天固定时刻的一次性闹钟，触发后由接收器重新排下一天
 */

package com.black2716.paysnap.life

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * 到点提醒的闹钟。
 *
 * 为什么用 AlarmManager 而不是 WorkManager：WorkManager 的最小可靠周期是 15 分钟
 * 且会被系统按电量、待机桶任意推迟，「早上 8 点提醒」这种对时间点敏感的任务
 * 会被拖到中午才发，意义就没了。AlarmManager 允许指定具体时刻。
 *
 * 为什么用 setWindow 而不是 setExact：Android 12 起精确闹钟要
 * SCHEDULE_EXACT_ALARM 权限，用户不给就直接抛 SecurityException。
 * 提醒差十分钟无关紧要，不值得为此再要一个权限。
 */
object LifeReminderScheduler {

    /** 每天几点提醒。选 8 点：起床后、出门前，看到就知道今天要准备什么。 */
    val HOUR: LocalTime = LocalTime.of(8, 0)

    /** 窗口宽度。系统可能在这段区间里的任意时刻触发。 */
    private const val WINDOW_MILLIS = 10 * 60 * 1000L

    private const val REQUEST_CODE = 8_513

    /**
     * 下一次该在什么时刻触发。
     *
     * 今天 8 点还没到就用今天，已经过了就排明天 —— 用固定「明天」会让
     * 用户在 7:59 打开应用时白等一天。
     */
    fun nextTriggerMillis(nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val todayAt = today.atTime(HOUR).atZone(zone).toInstant().toEpochMilli()
        return if (todayAt > nowMillis) {
            todayAt
        } else {
            today.plusDays(1).atTime(HOUR).atZone(zone).toInstant().toEpochMilli()
        }
    }

    fun schedule(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val at = nextTriggerMillis(System.currentTimeMillis())
        runCatching {
            manager.setWindow(AlarmManager.RTC_WAKEUP, at, WINDOW_MILLIS, pendingIntent(context))
        }
    }

    fun cancel(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        runCatching { manager.cancel(pendingIntent(context)) }
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, LifeReminderReceiver::class.java).apply {
            action = LifeReminderReceiver.ACTION_CHECK
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            // FLAG_IMMUTABLE 是 Android 12+ 的硬要求；UPDATE_CURRENT 让改过的
            // extras 能生效（这里没有 extras，但保持一致更安全）。
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    /** 系统版本提示：Android 12 之后窗口闹钟的精度依赖「闹钟与提醒」权限，仅用于排查。 */
    fun canUseExactAlarms(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true
        } else {
            true
        }
}

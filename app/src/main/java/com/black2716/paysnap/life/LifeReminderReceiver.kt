/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeReminderReceiver.kt
 * 说明: 闹钟到点：扫一遍生活记录，把今天/明天到期的发成通知
 */

package com.black2716.paysnap.life

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.black2716.paysnap.MainActivity
import com.black2716.paysnap.PaysnapApp
import com.black2716.paysnap.R
import com.black2716.paysnap.data.LifeRecord
import com.black2716.paysnap.data.LifeTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * 到点提醒的接收器。
 *
 * 每次触发只做两件事：读库算「今天/明天到期」，发一条通知，然后把闹钟排到明天。
 * 不持有任何长期状态 —— 闹钟被系统清掉（重启、强制停止）后，
 * 只要应用再被打开一次就会重新排上。
 */
class LifeReminderReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_CHECK = "com.black2716.paysnap.life.REMINDER_CHECK"
        private const val CHANNEL_ID = "paysnap_life_reminder_v1"
        private const val NOTIFICATION_ID = 8_600
    }

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_CHECK && intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        // goAsync：onReceive 默认只有 10 秒且在主线程，读库必须挪走，
        // 又要告诉系统「我还没做完」，否则进程可能在写完通知前被回收。
        val pending = goAsync()
        val app = context.applicationContext as? PaysnapApp
        if (app == null) {
            pending.finish()
            return
        }
        val dao = app.container.lifeDao
        val enabled = app.container.settings.lifeReminderEnabled
        runCatching {
            val hits = runBlocking {
                withContext(Dispatchers.IO) {
                    if (!enabled) return@withContext emptyList()
                    val templates = dao.allTemplates()
                    if (templates.isEmpty()) return@withContext emptyList()
                    val tplById = templates.associateBy { it.id }
                    val fieldsById = templates.associate {
                        it.id to LifeFieldCodec.decodeFields(it.fieldsConfig)
                    }
                    val records = dao.allRecordsOnce()
                    LifeReminder.scan(
                        candidates = records.mapNotNull { rec ->
                            toCandidate(rec, tplById[rec.templateId], fieldsById[rec.templateId].orEmpty())
                        },
                        todayEpochDay = LocalDate.now().toEpochDay()
                    )
                }
            }
            if (hits.isNotEmpty()) notify(context, hits)
        }
        // 无论成功失败都排下一天：一次异常不该让提醒永久停掉。
        if (enabled) LifeReminderScheduler.schedule(context)
        pending.finish()
    }

    private fun toCandidate(
        rec: LifeRecord,
        tpl: LifeTemplate?,
        fields: List<com.black2716.paysnap.life.LifeFieldConfig>
    ): LifeReminder.Candidate? {
        if (tpl == null) return null
        val values = LifeFieldCodec.decodeValues(rec.values)
        val dueField = fields.firstOrNull { it.role == com.black2716.paysnap.life.LifeFieldRole.DUE } ?: return null
        val dueDay = values[dueField.key]?.toLongOrNull()?.div(86_400_000L) ?: return null
        val titleField = fields.firstOrNull { it.role == com.black2716.paysnap.life.LifeFieldRole.TITLE }
        val title = titleField?.let { values[it.key] }?.takeIf { it.isNotBlank() } ?: tpl.name
        val doneField = fields.firstOrNull { it.role == com.black2716.paysnap.life.LifeFieldRole.DONE }
        val done = doneField?.let { values[it.key] == "true" } ?: false
        return LifeReminder.Candidate(
            recordId = rec.id,
            templateName = tpl.name,
            title = title,
            dueEpochDay = dueDay,
            done = done,
            // 语义看持久化的 kind，名字只作兜底（见 LifeTemplateKind 的注释）。
            yearly = tpl.isYearlyTemplate()
        )
    }

    private fun notify(context: Context, hits: List<LifeReminder.Hit>) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        ensureChannel(manager)

        val first = hits.first()
        val title = if (hits.size == 1) first.templateName + " · 今天提醒" else "今天有 " + hits.size + " 件事"
        // 多条时列前三条：通知详情展开也就三行左右，再多没人看完。
        val body = hits.take(3).joinToString("\n") { it.text } +
            if (hits.size > 3) "\n等 " + hits.size + " 条" else ""

        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(first.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()

        runCatching { manager.notify(NOTIFICATION_ID, notification) }
    }

    private fun ensureChannel(manager: NotificationManager) {
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        // DEFAULT 而非 HIGH：生活提醒是「知道了就行」的信息，
        // 用 HIGH 每次都会打断当前操作，几天后用户就会把整个应用的通知关掉。
        val channel = NotificationChannel(
            CHANNEL_ID,
            "生活提醒",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply { description = "生日、纪念日、倒计时到期前一天提醒" }
        manager.createNotificationChannel(channel)
    }
}

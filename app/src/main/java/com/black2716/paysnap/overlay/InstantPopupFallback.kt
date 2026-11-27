/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: InstantPopupFallback.kt
 * 说明: 悬浮窗起不来时的普通通知兜底
 */

package com.black2716.paysnap.overlay

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.black2716.paysnap.MainActivity
import com.black2716.paysnap.R
import com.black2716.paysnap.util.Money

/**
 * 悬浮窗无法显示时的兜底：发一条普通通知。
 *
 * 为什么需要它：Android 12+ 禁止后台启动前台服务，而悬浮窗必须跑在前台服务里。
 * 微信/支付宝的支付通知到达时应用通常处于后台，此时弹窗请求会被系统拒绝。
 * 但**普通通知没有这个限制** —— 发一条带金额的通知，用户点一下照样能进确认页。
 *
 * 与悬浮窗的差别：
 * - 悬浮窗：立刻盖在最上层，必须点一下或等 8 秒自动收起；
 * - 普通通知：进通知栏，不打扰，用户方便时再处理。
 * 后台场景下后者反而更合适。
 */
object InstantPopupFallback {

    /**
     * 渠道 id 带版本号。
     *
     * 原因：NotificationChannel 一旦创建，重要性就被系统锁定，且
     * **删掉同 id 再重建也不一定恢复成新设置**（系统会保留用户对旧渠道的调整）。
     * 实测删了重建仍是 IMPORTANCE_DEFAULT。
     * 唯一可靠的办法是换一个新 id —— 系统视之为全新渠道，按代码里的设置创建。
     */
    const val CHANNEL_ID = "paysnap_pending_v2"

    /** v1 旧渠道 id，仅用于清理。 */
    private const val LEGACY_CHANNEL_ID = "paysnap_pending"
    private const val NOTIFICATION_ID_BASE = 7_400

    /**
     * @param txnId 用于在点击后跳转到对应记录。
     */
    fun notify(
        context: Context,
        txnId: Long,
        amountCents: Long,
        isIncome: Boolean,
        counterparty: String,
        accountName: String
    ) {
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            ensureChannel(manager)

            val display = (if (isIncome) "+" else "-") + "¥" + Money.format(amountCents)
            val detail = buildString {
                if (counterparty.isNotBlank()) append(counterparty)
                if (accountName.isNotBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(accountName)
                }
                if (isEmpty()) append("待确认")
            }

            val intent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(MainActivity.EXTRA_OVERLAY_EDIT_TXN_ID, txnId)
            }
            val pending = PendingIntent.getActivity(
                context,
                // 每条记录一个独立 PendingIntent，否则 extras 会被复用覆盖
                (txnId % Int.MAX_VALUE).toInt(),
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("待确认 · 未入账")
                .setContentText("$display  $detail")
                .setStyle(NotificationCompat.BigTextStyle().bigText("$display  $detail"))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(pending)
                .build()

            manager.notify(NOTIFICATION_ID_BASE + (txnId % 1_000).toInt(), notification)
        }
    }

    private fun ensureChannel(manager: NotificationManager) {
        // 渠道一旦创建，重要性就不可再改（系统有意为之）。
        // 所以要升级旧渠道时，只能先删再建 —— 否则用户设备上会一直停留在
        // DEFAULT 重要性，表现为「通知发了但完全注意不到」。
        // 清掉 v1 旧渠道，避免设置页里出现两条同名渠道
        manager.deleteNotificationChannel(LEGACY_CHANNEL_ID)

        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        // 用 HIGH 而不是 DEFAULT：
        // 实测 DEFAULT 会被系统折进「消息分组」，用户根本注意不到 ——
        // 那样兜底就失去意义了。HIGH 会浮到通知栏顶部并触发提示音。
        val channel = NotificationChannel(
            CHANNEL_ID,
            "待确认记账",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "收到支付但无法弹悬浮窗时，用通知提醒确认"
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }
}

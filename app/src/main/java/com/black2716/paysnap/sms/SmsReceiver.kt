/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: SmsReceiver.kt
 * 说明: 银行/支付短信接收广播
 */

package com.black2716.paysnap.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.black2716.paysnap.PaysnapApp
import com.black2716.paysnap.notify.TraceStage
import kotlinx.coroutines.launch

/**
 * 短信入账通道。
 *
 * 三个必须做对的点：
 *
 * 1. 多段短信要拼接。长短信会被拆成多条 PDU，只取 messages[0] 会丢掉后半段的金额或单号。
 * 2. 用运营商时间戳而不是本机时间。短信可能延迟数小时送达，用收到时间会把昨天的消费
 *    记到今天，跨月时还会记错账期。
 * 3. 用 goAsync() + 协程写库。onReceive 运行在主线程，写 Room 是 IO，不切线程会 ANR。
 *
 * 解析失败的短信（绝大多数）直接静默返回，不打日志、不弹提示。
 */
class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val messages = runCatching {
            Telephony.Sms.Intents.getMessagesFromIntent(intent)
        }.getOrNull().orEmpty()
        if (messages.isEmpty()) return

        // 1. 拼接多段短信；2. 取运营商时间戳（PDU 里的 timestampMillis）
        val sender = messages[0].originatingAddress.orEmpty()
        val fullBody = messages.joinToString(separator = "") { it.messageBody.orEmpty() }
        val carrierTimestamp = messages[0].timestampMillis
            .takeIf { it > 0 }
            ?: System.currentTimeMillis()

        val app = context.applicationContext as? PaysnapApp ?: return

        // 入口留痕：这一行能明确区分「广播根本没到」和「到了但没解析出来」。
        // 真机上曾出现「短信毫无反应」，而当时既没有日志也没有诊断记录，
        // 只能靠猜 —— 加上这条之后，用户在诊断页就能看到每一条收到的短信走到了哪一步。
        app.container.trace.record(
            TraceStage.SMS_RECEIVED,
            sender + " len=" + fullBody.length + " " + fullBody.take(30)
        )

        val incoming = SmsParser.parse(fullBody, sender, carrierTimestamp)
        if (incoming == null) {
            // 解析失败不再静默：与通知通道保持一致，把原文留进诊断。
            // 大部分是验证码/营销短信（正常忽略），但银行改文案时也能在这里发现。
            val knownSender = ChinaSmsPatterns.matchSender(sender) != null
            app.container.recordUnrecognized(
                packageName = "sms:" + sender,
                title = if (knownSender) "已知来源 · 未解析" else "未知来源",
                text = fullBody,
                reason = if (knownSender) "来自银行/支付号码，但没解析出金额或方向" else "发送方不在已知号码列表"
            )
            return
        }

        val pending = goAsync()
        app.container.scope.launch {
            try {
                // 只有真正新增的才弹窗；补充或重复都不打扰用户
                val outcome = app.container.repository.ingest(incoming)
                app.container.maybeShowPopup(context, outcome, incoming)
            } catch (e: Exception) {
                // 单条短信处理失败不应影响后续短信，也不应向用户报错
            } finally {
                pending.finish()
            }
        }
    }
}

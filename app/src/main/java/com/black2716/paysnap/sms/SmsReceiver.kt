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

        val incoming = SmsParser.parse(fullBody, sender, carrierTimestamp) ?: return
        val app = context.applicationContext as? PaysnapApp ?: return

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

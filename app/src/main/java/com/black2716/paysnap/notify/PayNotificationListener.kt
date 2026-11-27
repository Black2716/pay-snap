/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-10-31
 * 协议: Apache License 2.0
 *
 * 文件: PayNotificationListener.kt
 * 说明: 支付通知监听服务
 */

package com.black2716.paysnap.notify

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.black2716.paysnap.PaysnapApp
import com.black2716.paysnap.notify.TraceStage
import com.black2716.paysnap.data.AccountType
import com.black2716.paysnap.ingest.IngestChannel
import com.black2716.paysnap.ingest.IncomingTxn
import kotlinx.coroutines.launch

class PayNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        // 投递追踪：只记包名与是否常驻，不记内容。
        // 用来回答「通知到底有没有送到 App」——这是排查漏记的第一道分界线：
        // 没送到 = 权限/系统限制；送到了没记上 = 解析规则问题。
        // 计算「通知发出」到「我们收到」的延迟。
        //
        // 这是识别「系统冻结后台进程」的关键指标：
        // 延迟达到数十秒甚至几分钟，说明 App 被挂起、通知积压在队列里，
        // 直到用户打开 App 才被一次性投递 —— 表现就是「只有打开 App 才弹」。
        val delayMs = (System.currentTimeMillis() - sbn.postTime).coerceAtLeast(0)
        val delayLabel = when {
            delayMs < 3_000 -> ""
            delayMs < 30_000 -> " 延迟" + (delayMs / 1000) + "秒"
            else -> " 延迟" + (delayMs / 60_000) + "分钟（后台被冻结）"
        }

        android.util.Log.d(
            "PaysnapNotify",
            "delivered: " + sbn.packageName + " ongoing=" + sbn.isOngoing + " delay=" + delayMs + "ms"
        )
        (applicationContext as? PaysnapApp)?.container?.trace?.record(
            TraceStage.DELIVERED,
            sbn.packageName + " ongoing=" + sbn.isOngoing + delayLabel
        )

        // 本应用自己的通知（悬浮窗前台服务、待确认提醒）绝不参与记账，
        // 也不进诊断缓存 —— 否则会自我循环刷屏。
        if (sbn.packageName == packageName) return

        if (sbn.isOngoing) return

        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = buildString {
            append(extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty())
            append(' ')
            append(extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty())
            val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            if (lines != null) append(' ').append(lines.joinToString(" "))
        }

        val app = applicationContext as? PaysnapApp ?: return

        // ---- 顺序很重要：先解析，再判断要不要 ----
        //
        // 旧实现的顺序是「先按包名白名单过滤，再解析」，后果是：
        // 不在白名单里的 App 发来一条**完全可解析**的动账通知，会在第一步就被丢掉，
        // 而且什么都不留下 —— 用户只看到「没记上」，无从排查。
        // 建行的「动账提醒」（com.chinamworld.main）就是这么被漏掉的。
        //
        // 现在改成先解析：解析不出来的一律当普通通知忽略（本来就不是支付），
        // 解析得出来的，再看包名是否可接受；不可接受就记进诊断页，让问题可见。
        val outcome = PayNotificationParser.parseDetailed(sbn.packageName, title, text)
        if (outcome is PayNotificationParser.Outcome.NoAmount ||
            outcome is PayNotificationParser.Outcome.NoDirection
        ) {
            // 解析不出金额，但**不能直接丢掉**：
            // 这类通知多半是真的发生了支付（例如云闪付只写「付款完成，请稍后查看详情」）。
            // 丢掉等于用户永远不知道有钱出去；留着让用户自己补金额，才是有用的降级。
            //
            // 做法：落一条 amount=0 的待确认记录（标记为待补金额），并弹窗/通知提示。
            val type = accountTypeFor(sbn.packageName, packageName)
            if (type != null) {
                app.container.scope.launch {
                    runCatching {
                        val incoming = IncomingTxn(
                            channel = IngestChannel.NOTIFICATION,
                            amountCents = 0L,
                            kind = com.black2716.paysnap.data.TxnKind.EXPENSE,
                            accountType = type,
                            counterparty = "",
                            refNo = null,
                            rawText = text,
                            time = sbn.postTime.takeIf { it > 0 } ?: System.currentTimeMillis(),
                            sourcePackage = sbn.packageName,
                            // 金额 + 时间 都相同才判同一笔（此分支金额未知，用 0 占位）
                            sourceKey = noticeFingerprint(sbn, 0L, sbn.postTime)
                        )
                        val newId = app.container.repository.ingestUnparsed(
                            incoming,
                            reason = when (outcome) {
                                PayNotificationParser.Outcome.NoAmount -> "通知里没有金额，请补填"
                                else -> "无法判断收支方向，请确认"
                            }
                        )
                        if (newId != null) {
                            // 金额未知也要提醒：否则用户不知道有钱出去了
                            app.container.maybeShowPopup(
                                app,
                                com.black2716.paysnap.data.IngestOutcome.Inserted(newId),
                                incoming
                            )
                        }
                    }
                }
            }
            return
        }
        if (outcome !is PayNotificationParser.Outcome.Parsed) return

        val type = accountTypeFor(sbn.packageName, packageName)
        if (type == null) {
            // 解析成功但发送方不可接受。这里要区分两种情况：
            //
            // a) 短信 App 的通知 —— **必须静默忽略**，不能留证。
            //    短信本身有独立通道且已做发送号白名单校验；
            //    它的通知再记一遍纯属噪声。实测这类占了诊断缓存的 14/16 条，
            //    把真正有用的信息全挤掉了。
            //
            // b) 未知的第三方 App —— 留证，因为这可能是漏掉的一家银行。
            app.container.trace.record(
                TraceStage.SOURCE_REJECTED,
                "${sbn.packageName} 不在允许列表（已入诊断）"
            )
            if (!NotificationSourceRouter.isSmsPackage(sbn.packageName)) {
                app.container.recordUnrecognized(
                    packageName = sbn.packageName,
                    title = title,
                    text = text,
                    reason = "能解析出金额，但发送方不在允许列表（该通知未入账）"
                )
            }
            return
        }

        val captured = outcome.captured
        app.container.trace.record(
            TraceStage.PARSED,
            "${sbn.packageName} amount=${captured.amountCents} kind=${captured.kind}"
        )

        app.container.scope.launch {
            runCatching {
                // 走统一入账通道：与短信通道共用去重规则，避免同一次支付被记两次。
                val incoming = IncomingTxn(
                    channel = IngestChannel.NOTIFICATION,
                    amountCents = captured.amountCents,
                    kind = captured.kind,
                    accountType = type,
                    // 云闪付/微信的通知里带「交易对象」，能抽到就直接填，
                    // 抽不到也没关系，用户确认时手填。
                    counterparty = captured.counterparty,
                    refNo = captured.refNo,
                    rawText = captured.text,
                    time = sbn.postTime.takeIf { it > 0 } ?: System.currentTimeMillis(),
                    sourcePackage = sbn.packageName,
                    sourceKey = noticeFingerprint(sbn, captured.amountCents, sbn.postTime)
                )
                val outcome = app.container.repository.ingest(incoming)
                app.container.trace.record(
                    if (outcome is com.black2716.paysnap.data.IngestOutcome.Inserted) {
                        TraceStage.INGESTED
                    } else {
                        TraceStage.DUPLICATE
                    },
                    "${outcome::class.simpleName} txn=${incoming.amountCents}分"
                )
                app.container.maybeShowPopup(app, outcome, incoming)
            }
        }
    }

    private fun accountTypeFor(pkg: String, selfPackage: String): AccountType? =
        NotificationSourceRouter.accountTypeFor(pkg, selfPackage)

    /**
     * 通知幂等指纹：包名 + 金额 + 交易时间。
     *
     * 演进过程（两次都踩了坑）：
     * 1. 最初用 (包名 + 通知 id + postTime)：重投时 postTime 会变，去重失效 -> 多记。
     * 2. 改成内容哈希：重投挡住了，但内容相同的两笔真实交易互撞 ——
     *    实测连续两笔 0.01 元微信支付，第二笔被判重复丢弃 -> 漏记。
     *
     * 现在的判据：金额与时间都相同才算同一笔。
     * - 金额不同 -> 两笔；
     * - 时间不同（按秒）-> 两笔；
     * - 两者都相同 -> 同一条通知的重复投递。
     *
     * 宁可多记也不漏记。
     */
    private fun noticeFingerprint(
        sbn: StatusBarNotification,
        amountCents: Long,
        postTime: Long
    ): String = sbn.packageName + "|" + amountCents + "|" + (postTime / 1000L)

    companion object {
        const val WECHAT_PACKAGE = NotificationSourceRouter.WECHAT_PACKAGE
        const val ALIPAY_PACKAGE = NotificationSourceRouter.ALIPAY_PACKAGE
        const val UNIONPAY_PACKAGE = NotificationSourceRouter.UNIONPAY_PACKAGE
    }
}

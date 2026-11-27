/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: NotificationSourceRouter.kt
 * 说明: 通知来源到账户类型的路由规则
 */

package com.black2716.paysnap.notify

import com.black2716.paysnap.data.AccountType

/**
 * 通知来源（包名）→ 落账账户类型。
 *
 * 抽成独立对象而不是留在 [PayNotificationListener] 里，原因有两点：
 * 1. Listener 是 Android 组件，纯 JVM 测不了；这段路由规则却是「钱记到哪个账户」的关键，必须能测。
 * 2. 银行 App 有几十家，规则会持续调整，独立出来便于审阅与扩展。
 */
object NotificationSourceRouter {

    const val WECHAT_PACKAGE = "com.tencent.mm"
    const val ALIPAY_PACKAGE = "com.eg.android.AlipayGphone"
    const val UNIONPAY_PACKAGE = "com.unionpay"

    /**
     * 判断来源是否可入账；返回 null 表示应当拒绝。
     *
     * 三类来源：
     * 1. 已知支付平台：显式映射到各自账户；
     * 2. 疑似银行 App：交给 [PayNotificationParser.looksLikeBankNotice] 排除法放行，统一归 BANK；
     * 3. 其余（含各家短信 App）：拒绝。
     *
     * 第 3 条是刻意的：短信已有独立通道并做发送号白名单校验，
     * 如果同一条短信再从通知通道进来一次，会绕过那层校验，
     * 让陌生号码的短信也能被记成交易。
     */
    /** 各家短信 App。它们有独立通道，通知不应参与记账，也不该进诊断缓存。 */
    private val SMS_PACKAGES = listOf(
        "com.android.mms",
        "com.android.messaging",
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        "com.oneplus.mms",
        "com.coloros.mms",
        "com.heytap.mms",
        "com.xiaomi.mms",
        "com.miui.mms"
    )

    fun isSmsPackage(packageName: String): Boolean =
        SMS_PACKAGES.any { packageName == it || packageName.startsWith("$it.") }

    /**
     * 本应用包名。
     *
     * 必须传进来而不是写死：fork 改名后包名会变，写死会让「排除自己」失效。
     * 实测过后果 —— 轻账自己的悬浮窗前台通知被当成支付来源，
     * 反复记「来源被拒」进诊断页，一次弹窗能刷 5 条噪声。
     */
    fun accountTypeFor(packageName: String, selfPackage: String? = null): AccountType? {
        if (selfPackage != null && packageName == selfPackage) return null
        return when (packageName) {
            WECHAT_PACKAGE -> AccountType.WECHAT
            ALIPAY_PACKAGE -> AccountType.ALIPAY
            UNIONPAY_PACKAGE -> AccountType.UNIONPAY
            else -> if (PayNotificationParser.looksLikeBankNotice(packageName)) {
                AccountType.BANK
            } else {
                null
            }
        }
    }
}

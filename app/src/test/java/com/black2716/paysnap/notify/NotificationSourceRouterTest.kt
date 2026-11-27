/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: NotificationSourceRouterTest.kt
 * 说明: 通知来源路由规则测试
 */

package com.black2716.paysnap.notify

import com.black2716.paysnap.data.AccountType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 这条规则决定「钱记到哪个账户」，判错会直接体现在账目上，必须有测试守住。
 */
class NotificationSourceRouterTest {

    @Test
    fun `known payment platforms map to their own accounts`() {
        assertEquals(AccountType.WECHAT, NotificationSourceRouter.accountTypeFor("com.tencent.mm"))
        assertEquals(
            AccountType.ALIPAY,
            NotificationSourceRouter.accountTypeFor("com.eg.android.AlipayGphone")
        )
        assertEquals(AccountType.UNIONPAY, NotificationSourceRouter.accountTypeFor("com.unionpay"))
    }

    /**
     * 回归用例：建设银行「动账提醒」的通知来自 com.chinamworld.main。
     *
     * 这是真实漏记事件 —— 用户付了 22.90 元，待确认里没有。
     * 根因是旧实现「先按包名白名单过滤、再解析」，该包名不在白名单里就被直接丢弃。
     * 现在白名单外的来源统一走排除法放行，归到 BANK 账户。
     */
    @Test
    fun `ccb bank notice is routed to bank account`() {
        assertEquals(AccountType.BANK, NotificationSourceRouter.accountTypeFor("com.chinamworld.main"))
    }

    @Test
    fun `other bank apps are also routed to bank account`() {
        listOf(
            "com.icbc",
            "com.chinamworld.bocmbci",
            "com.cmbchina.ccd.pluto.cmbActivity",
            "com.android.bankabc",
            "com.bankcomm.Bankcomm"
        ).forEach { pkg ->
            assertEquals("pkg=$pkg", AccountType.BANK, NotificationSourceRouter.accountTypeFor(pkg))
        }
    }

    /**
     * 短信 App 必须拒绝。
     *
     * 短信已有独立通道并做发送号白名单校验；若通知通道也放行，
     * 同一条短信会被收两次，且陌生号码能绕过校验进来。
     */
    @Test
    fun `sms apps are rejected`() {
        listOf(
            "com.android.mms",
            "com.google.android.apps.messaging",
            "com.samsung.android.messaging",
            "com.coloros.mms",
            "com.miui.mms"
        ).forEach { pkg ->
            assertNull("pkg=$pkg should be rejected", NotificationSourceRouter.accountTypeFor(pkg))
        }
    }

    @Test
    fun `system ui packages are rejected`() {
        listOf(
            "com.android.systemui",
            "com.android.settings",
            "com.android.launcher3"
        ).forEach { pkg ->
            assertNull("pkg=$pkg should be rejected", NotificationSourceRouter.accountTypeFor(pkg))
        }
    }

    @Test
    fun `own app notifications are rejected`() {
        // 本应用自己的通知（如悬浮窗前台通知）不能再被当作支付来源
        assertNull(NotificationSourceRouter.accountTypeFor("com.black2716.paysnap"))
    }

    /**
     * 回归用例：本应用的通知必须被排除，且包名不能写死。
     *
     * 实测问题：悬浮窗的前台服务通知（com.black2716.paysnap）被当成支付来源，
     * 反复记「来源被拒」进诊断页 —— 一次弹窗刷了 5 条噪声，
     * 把真正的诊断信息全淹没了。
     * 更严重的是：fork 改名后包名会变，写死就失效。
     */
    @Test
    fun `self package is rejected even when renamed`() {
        // 传 selfPackage 时，无论它叫什么名字都该拒绝
        assertNull(
            NotificationSourceRouter.accountTypeFor(
                "com.example.mymoney",
                selfPackage = "com.example.mymoney"
            )
        )
        // **不传 selfPackage 时它会被放行** —— 因为 looksLikeBankNotice 用排除法，
        // 任何不在排除列表里的包名都当疑似银行。
        // 这正是要点：排除自己不能靠排除列表里的硬编码包名，
        // 必须由调用方把当前包名传进来，改名后才不会失效。
        assertEquals(
            AccountType.BANK,
            NotificationSourceRouter.accountTypeFor("com.example.mymoney")
        )
        assertNull(
            NotificationSourceRouter.accountTypeFor(
                "com.example.mymoney",
                selfPackage = "com.example.mymoney"
            )
        )
    }

    @Test
    fun `self exclusion does not affect other senders`() {
        assertEquals(
            AccountType.WECHAT,
            NotificationSourceRouter.accountTypeFor("com.tencent.mm", selfPackage = "com.black2716.paysnap")
        )
        assertEquals(
            AccountType.BANK,
            NotificationSourceRouter.accountTypeFor("com.chinamworld.main", selfPackage = "com.black2716.paysnap")
        )
    }
}

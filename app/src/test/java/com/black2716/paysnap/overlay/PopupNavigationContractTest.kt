/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: PopupNavigationContractTest.kt
 * 说明: 悬浮窗跳转的契约测试
 */

package com.black2716.paysnap.overlay

import com.black2716.paysnap.ui.NavRoutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 跳转链路的两个契约。
 *
 * 这两处都曾经踩过坑：
 * 1. extra key 手写字符串，与 MainActivity 的常量一旦不一致，
 *    表现是「Activity 起来了但 id 为空」→ 跳到首页而不是记录页；
 * 2. 路由模板与拼装函数不一致，navigate 匹配不到 destination → 静默无反应。
 */
class PopupNavigationContractTest {

    @Test
    fun `record route template matches the builder`() {
        // 模板里的占位名必须与 ARG_TXN_ID 一致，否则 navArgument 绑不上
        assertTrue(
            "template should contain arg name",
            NavRoutes.RECORD.contains("{" + NavRoutes.ARG_TXN_ID + "}")
        )
    }

    @Test
    fun `record builder produces a route matching the template`() {
        val built = NavRoutes.record(42L)
        assertEquals("record?txnId=42", built)
        // 把模板的占位符换成实际值后应完全相同
        val fromTemplate = NavRoutes.RECORD.replace("{" + NavRoutes.ARG_TXN_ID + "}", "42")
        assertEquals(fromTemplate, built)
    }

    @Test
    fun `null id means new transaction`() {
        assertEquals("record?txnId=-1", NavRoutes.record(null))
        assertEquals(NavRoutes.NEW_TXN_ID, -1L)
    }
}

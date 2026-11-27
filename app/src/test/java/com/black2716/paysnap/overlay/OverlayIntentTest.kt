/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: OverlayIntentTest.kt
 * 说明: 悬浮窗 txnId 判定测试
 */

package com.black2716.paysnap.overlay

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 回归：「开始测试」点一下就退出。
 *
 * 根因是服务用 `txnId <= 0` 判定非法，而测试哨兵是负数。
 * 这类「符号值承担语义」的写法很容易在改动中失配，所以抽成显式分类并加测试。
 */
class OverlayIntentTest {

    private val testId = -2L

    @Test
    fun `positive id is a real transaction`() {
        assertEquals(OverlayIntent.Kind.REAL_TXN, OverlayIntent.classify(1L, testId))
        assertEquals(OverlayIntent.Kind.REAL_TXN, OverlayIntent.classify(9_999L, testId))
    }

    @Test
    fun `test sentinel is recognised even though it is negative`() {
        assertEquals(OverlayIntent.Kind.TEST, OverlayIntent.classify(testId, testId))
    }

    @Test
    fun `zero and other negatives are invalid`() {
        assertEquals(OverlayIntent.Kind.INVALID, OverlayIntent.classify(0L, testId))
        assertEquals(OverlayIntent.Kind.INVALID, OverlayIntent.classify(-1L, testId))
        assertEquals(OverlayIntent.Kind.INVALID, OverlayIntent.classify(-3L, testId))
    }
}

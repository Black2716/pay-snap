/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: OverlayIntent.kt
 * 说明: 悬浮窗启动参数的有效性判定
 */

package com.black2716.paysnap.overlay

/**
 * 悬浮窗启动时 txnId 的合法性判定。
 *
 * 抽成纯函数是因为这里出过一次线上 bug：
 * 服务里写成 `if (txnId <= 0) stopSelf()`，而测试入口传的是负数哨兵，
 * 结果「开始测试」一点就退出，什么都不显示。
 * 符号值不能作为唯一依据 —— 必须显式区分「真实记录 / 测试哨兵 / 非法」。
 */
object OverlayIntent {

    /** 真实记录：自增 id，必为正。
     * 测试哨兵：负数，仅用于界面自检，不会写库。 */
    enum class Kind { REAL_TXN, TEST, INVALID }

    fun classify(txnId: Long, testTxnId: Long): Kind = when {
        txnId == testTxnId -> Kind.TEST
        txnId > 0L -> Kind.REAL_TXN
        else -> Kind.INVALID
    }
}

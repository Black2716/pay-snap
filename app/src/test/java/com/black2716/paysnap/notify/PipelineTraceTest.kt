/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: PipelineTraceTest.kt
 * 说明: 链路追踪阶段定义测试
 */

package com.black2716.paysnap.notify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 链路追踪是用户自查的唯一入口（普通用户看不了 logcat），
 * 阶段定义必须覆盖「从通知到跳转」的完整路径，且每个阶段都有中文标签。
 */
class PipelineTraceTest {

    @Test
    fun `all stages have readable labels`() {
        TraceStage.entries.forEach { stage ->
            assertTrue("stage=$stage should have a label", stage.label.isNotBlank())
        }
    }

    @Test
    fun `stages cover the full pipeline`() {
        // 一次成功的自动记账必须能走到这五个阶段
        val required = listOf(
            TraceStage.DELIVERED,
            TraceStage.PARSED,
            TraceStage.INGESTED,
            TraceStage.POPUP_START,
            TraceStage.OVERLAY_SHOWN
        )
        required.forEach { assertTrue("missing $it", TraceStage.entries.contains(it)) }
    }

    @Test
    fun `failure stages exist for every step that can fail`() {
        // 每个可能失败的环节都要有对应阶段，否则用户看到「卡住了」却不知卡哪
        val failures = listOf(
            TraceStage.PARSE_FAILED,
            TraceStage.SOURCE_REJECTED,
            TraceStage.POPUP_FAILED,
            TraceStage.OVERLAY_FAILED,
            TraceStage.NAV_FAILED
        )
        failures.forEach { assertTrue("missing $it", TraceStage.entries.contains(it)) }
    }

    @Test
    fun `stage count is stable`() {
        // 阶段数量变化意味着诊断页展示逻辑要同步调整，这里显式记录
        // 16 = 原 15 个阶段 + 短信送达（SMS_RECEIVED）。
        // 加阶段时这个数字必须同步改，否则这里会先失败，提醒去看诊断页展示逻辑。
        assertEquals(16, TraceStage.entries.size)
    }
}

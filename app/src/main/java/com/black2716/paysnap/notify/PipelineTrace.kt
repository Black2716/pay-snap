/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: PipelineTrace.kt
 * 说明: 自动记账全链路事件追踪（可在应用内查看）
 */

package com.black2716.paysnap.notify

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 链路阶段。顺序即一次支付经过的完整流程。 */
enum class TraceStage(val label: String) {
    DELIVERED("通知送达"),
    PARSED("解析成功"),
    PARSE_FAILED("解析失败"),
    SOURCE_REJECTED("来源被拒"),
    INGESTED("已入账"),
    DUPLICATE("判定重复"),
    POPUP_GATE("弹窗判定"),
    POPUP_START("启动服务"),
    POPUP_FAILED("启动失败"),
    OVERLAY_SHOWN("悬浮窗显示"),
    OVERLAY_FAILED("悬浮窗失败"),
    FALLBACK("退回通知"),
    NAV_START("开始跳转"),
    NAV_DONE("跳转完成"),
    NAV_FAILED("跳转失败")
}

/**
 * 一条链路事件。
 *
 * @param detail 关键参数，例如包名、金额、被拦原因。
 */
data class TraceEvent(
    val stage: TraceStage,
    val detail: String,
    val time: Long
)

/**
 * 自动记账链路追踪。
 *
 * 为什么要有它：用户反馈「没弹窗」时，`logcat` 对普通用户不可达。
 * 把每个阶段都记下来、在应用内展示，用户自己就能看到卡在哪一步 ——
 * 是通知没送达、解析失败、还是悬浮窗被系统拒了。
 *
 * 存储用 SharedPreferences 环形缓冲（最多 [MAX_ENTRIES] 条），
 * 与账目数据完全隔离，清空它不影响任何记录。
 */
class PipelineTrace(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    /** 读取全部事件（新→旧）。 */
    fun all(): List<TraceEvent> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { o ->
                    val stageName = o.optString("stage")
                    val stage = TraceStage.entries.firstOrNull { it.name == stageName }
                        ?: return@let null
                    TraceEvent(stage, o.optString("detail"), o.optLong("time"))
                }
            }
        }.getOrDefault(emptyList())
    }

    /** 记录一个阶段。失败绝不影响主流程。 */
    fun record(stage: TraceStage, detail: String) {
        runCatching {
            val list = all()
            val merged = (listOf(TraceEvent(stage, detail, System.currentTimeMillis())) + list)
                .take(MAX_ENTRIES)
            val arr = JSONArray()
            merged.forEach { e ->
                arr.put(JSONObject().apply {
                    put("stage", e.stage.name)
                    put("detail", e.detail)
                    put("time", e.time)
                })
            }
            prefs.edit().putString(KEY, arr.toString()).apply()
        }
    }

    fun clear() {
        prefs.edit().remove(KEY).apply()
    }

    companion object {
        const val MAX_ENTRIES = 200
        private const val FILE_NAME = "paysnap_trace"
        private const val KEY = "pipeline_events"
    }
}

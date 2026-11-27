/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: UnrecognizedNotice.kt
 * 说明: 未识别支付通知的留存与诊断
 */

package com.black2716.paysnap.notify

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * 一条被判定为「疑似支付、但没解析出金额或方向」的通知。
 *
 * @param packageName 来源包名
 * @param title 通知标题原文
 * @param text 通知正文原文（已按 EXTRA_TEXT/BIG_TEXT/LINES 拼接）
 * @param reason 未识别的具体原因，便于区分是文案变体还是不相关
 * @param time 收到时间
 */
data class UnrecognizedNotice(
    val packageName: String,
    val title: String,
    val text: String,
    val reason: String,
    val time: Long
)

/**
 * 未识别通知的环形缓存（最多 [MAX_ENTRIES] 条）。
 *
 * 为什么需要它：通知解析靠「关键词 + 金额正则」反推，官方改一次文案识别率就下降，
 * 而且**没有任何报错**——用户只会觉得「这笔记账没记上」。没有原文留存，
 * 开发者只能盲猜文案。这里把疑似支付但没解析成功的通知原样留下，
 * 用户在诊断页能直接把原文发出来，据此调规则。
 *
 * 存 SharedPreferences 而不是新开一张表：这是临时诊断数据，
 * 不值得为它做一次数据库迁移；条数也有上限，不会无限增长。
 */
class UnrecognizedNoticeStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    init {
        // 规则版本变了：旧记录按旧规则筛选，已不代表当前行为，直接清掉。
        if (prefs.getInt(KEY_VERSION, 0) != SCHEMA_VERSION) {
            prefs.edit()
                .remove(KEY)
                .putInt(KEY_VERSION, SCHEMA_VERSION)
                .apply()
        }
    }

    /** 读取全部留存记录（新→旧）。 */
    fun all(): List<UnrecognizedNotice> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.toNotice()
            }
        }.getOrDefault(emptyList())
    }

    /**
     * 追加一条。相同内容（包名+标题+正文）不重复记，避免同一通知反复更新时刷屏。
     */
    fun add(notice: UnrecognizedNotice) {
        val existing = all()
        val duplicated = existing.any {
            it.packageName == notice.packageName &&
                it.title == notice.title &&
                it.text == notice.text
        }
        if (duplicated) return

        val merged = (listOf(notice) + existing).take(MAX_ENTRIES)
        val array = JSONArray()
        merged.forEach { array.put(it.toJson()) }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    fun clear() {
        prefs.edit().remove(KEY).apply()
    }

    private fun UnrecognizedNotice.toJson(): JSONObject = JSONObject().apply {
        put("pkg", packageName)
        put("title", title)
        put("text", text)
        put("reason", reason)
        put("time", time)
    }

    private fun JSONObject.toNotice(): UnrecognizedNotice? = runCatching {
        UnrecognizedNotice(
            packageName = optString("pkg"),
            title = optString("title"),
            text = optString("text"),
            reason = optString("reason"),
            time = optLong("time")
        )
    }.getOrNull()

    companion object {
        /** 最多留 50 条：够看清最近几天的问题，又不至于把 prefs 撑大。 */
        const val MAX_ENTRIES = 50
        private const val FILE_NAME = "paysnap_diag"
        private const val KEY = "unrecognized_notices"

        /**
         * 存储格式版本。
         *
         * 每次修正「哪些通知该进缓存」的规则时递增，[UnrecognizedNoticeStore] 在读取时
         * 发现版本不符就整批丢弃 —— 否则旧规则写进去的噪声会一直留在页面上，
         * 用户会以为问题还在。实测过一次：短信 App 的通知占了 14/16 条，
         * 修完之后那些历史记录仍在，很误导。
         */
        const val SCHEMA_VERSION = 2
        private const val KEY_VERSION = "notices_schema"
    }
}

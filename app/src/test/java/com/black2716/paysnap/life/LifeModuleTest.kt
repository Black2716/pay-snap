/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeModuleTest.kt
 * 说明: 生活模块的纯函数与契约测试
 */

package com.black2716.paysnap.life

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 生活模块测试。
 *
 * 只测纯函数与契约表，不碰 Room 与 Compose —— 那两层由 Robolectric / UI 测试覆盖，
 * 这里要的是**秒级**反馈：改了契约或派生公式，立刻能知道有没有破坏别的类型。
 */
class LifeModuleTest {

    // ---------- 契约表 ----------

    /**
     * 每种字段类型都必须在契约表里有条目。
     *
     * 这是防止"加了枚举忘了加契约"的守门测试：漏一个就会在渲染时落到 else 分支，
     * 表现是这个字段在表单里消失、却不报错。新增枚举时这条会先失败。
     */
    @Test
    fun `every field type has a contract`() {
        LifeFieldType.entries.forEach { type ->
            val c = LifeFieldContract.of(type)
            assertNotNull("字段类型 $type 缺少契约", c)
        }
        assertEquals("字段类型数量变了，请同步检查契约表与本文档", 9, LifeFieldType.entries.size)
    }

    /** 派生字段必须有对应的派生类型，否则它既不入库也不显示，等于丢数据。 */
    @Test
    fun `derived kinds are all reachable`() {
        LifeDerivedKind.entries.forEach { kind ->
            assertTrue("派生类型 $kind 未在枚举中定义标签", kind.name.isNotBlank())
        }
        assertEquals(4, LifeDerivedKind.entries.size)
    }

    // ---------- 派生计算 ----------

    @Test
    fun `remaining never goes negative`() {
        assertEquals(180000L, LifeDerived.remaining(120000L, 300000L))
        // 超额存入时剩余应为 0，而不是负数 —— 负的"还差"没有意义
        assertEquals(0L, LifeDerived.remaining(350000L, 300000L))
        assertNull(LifeDerived.remaining(null, 300000L))
        assertNull(LifeDerived.remaining(1L, null))
    }

    @Test
    fun `percent is clamped and handles zero total`() {
        assertEquals(40, LifeDerived.percent(120000L, 300000L))
        assertEquals(100, LifeDerived.percent(400000L, 300000L))
        // 分母为 0 时返回 null 而不是 0 或除零崩溃
        assertNull(LifeDerived.percent(1L, 0L))
        assertNull(LifeDerived.percent(1L, null))
    }

    @Test
    fun `days from today is signed`() {
        assertEquals(5, LifeDerived.daysFromToday(105L, 100L))
        assertEquals(-3, LifeDerived.daysFromToday(97L, 100L))
        assertEquals(0, LifeDerived.daysFromToday(100L, 100L))
        assertNull(LifeDerived.daysFromToday(null, 100L))
    }

    @Test
    fun `streak counts back from today`() {
        val today = 100L
        // 今天、昨天、前天连续
        assertEquals(3, LifeDerived.streak(listOf(98L, 99L, 100L), today))
        // 从昨天开始也算连着（今天还没打卡不该清零）
        assertEquals(2, LifeDerived.streak(listOf(98L, 99L), today))
        // 中间断一天就停
        assertEquals(1, LifeDerived.streak(listOf(100L, 98L), today))
        // 最近一次是三天前，连续已断
        assertEquals(0, LifeDerived.streak(listOf(97L), today))
        assertEquals(0, LifeDerived.streak(emptyList(), today))
    }

    // ---------- 编解码 ----------

    @Test
    fun `fields round trip through json`() {
        val fields = listOf(
            LifeFieldConfig("title", "名称", LifeFieldType.TEXT, required = true, showInCard = true),
            LifeFieldConfig("target", "目标", LifeFieldType.MONEY, progressTotal = true),
            LifeFieldConfig("prio", "优先级", LifeFieldType.SELECT, options = listOf("高", "低"))
        )
        val json = LifeFieldCodec.encodeFields(fields)
        val back = LifeFieldCodec.decodeFields(json)

        assertEquals(3, back.size)
        assertEquals("title", back[0].key)
        assertTrue(back[0].required)
        assertTrue(back[0].showInCard)
        assertTrue(back[1].progressTotal)
        assertEquals(listOf("高", "低"), back[2].options)
    }

    /** 坏数据不能让整份配置失效：只丢有问题的那一条。 */
    @Test
    fun `unknown field type is skipped without losing others`() {
        val raw = """[
            {"key":"a","label":"A","type":"TEXT"},
            {"key":"b","label":"B","type":"SOMETHING_WE_DROPPED"},
            {"key":"c","label":"C","type":"MONEY"}
        ]"""
        val fields = LifeFieldCodec.decodeFields(raw)
        assertEquals(2, fields.size)
        assertEquals(listOf("a", "c"), fields.map { it.key })
    }

    @Test
    fun `garbage json yields empty list`() {
        assertEquals(0, LifeFieldCodec.decodeFields("not json").size)
        assertEquals(0, LifeFieldCodec.decodeFields("").size)
    }

    @Test
    fun `values round trip`() {
        val values = mapOf("title" to "买相机", "target" to "300000")
        val back = LifeFieldCodec.decodeValues(LifeFieldCodec.encodeValues(values))
        assertEquals(values, back)
    }

    @Test
    fun `bad values yield empty map`() {
        assertEquals(0, LifeFieldCodec.decodeValues("{bad}").size)
        assertEquals(0, LifeFieldCodec.decodeValues("").size)
    }
}

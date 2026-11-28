/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeTemplateKindTest.kt
 * 说明: 模板语义身份的判定
 */

package com.black2716.paysnap.life

import com.black2716.paysnap.data.LifeTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 语义身份的判定。
 *
 * 钉住的是那个只有真机才暴露的问题：语义一旦靠名字猜，
 * 用户改个名字就会静默失效 —— 提醒还在响，只是再也不会响在这一天。
 */
class LifeTemplateKindTest {

    private fun tpl(name: String, kind: String) = LifeTemplate(
        id = 1, name = name, category = "TIME", icon = "x",
        fieldsConfig = "[]", kind = kind, builtIn = true
    )

    @Test
    fun `birthday kind is yearly`() {
        assertTrue(tpl("生日", LifeTemplateKind.BIRTHDAY.name).isYearlyTemplate())
    }

    @Test
    fun `anniversary kind is yearly`() {
        assertTrue(tpl("结婚纪念", LifeTemplateKind.ANNIVERSARY.name).isYearlyTemplate())
    }

    @Test
    fun `renamed birthday still yearly because kind is persisted`() {
        // 用户把「生日」改名为「老妈生日提醒」：名字里已经没有精确的「生日」以外线索，
        // 但 kind 还在，提醒不能失效。
        assertTrue(tpl("老妈生日提醒", LifeTemplateKind.BIRTHDAY.name).isYearlyTemplate())
        assertTrue(tpl("妈妈的这一天", LifeTemplateKind.BIRTHDAY.name).isYearlyTemplate())
    }

    @Test
    fun `custom template named birthday does not become yearly`() {
        // 自建模板 kind 是空串（升级前建的）或显式 GENERIC，
        // 名字叫「生日」只是巧合同名，不该被按年重复。
        assertFalse(tpl("生日", LifeTemplateKind.GENERIC.name).isYearlyTemplate())
    }

    @Test
    fun `blank kind falls back to name`() {
        // 老库的行：kind 是空串。这时按名字兜底，与升级前行为一致。
        assertTrue(tpl("生日", "").isYearlyTemplate())
        assertFalse(tpl("倒计时", "").isYearlyTemplate())
    }

    @Test
    fun `unknown kind string is generic`() {
        assertEquals(LifeTemplateKind.GENERIC, tpl("x", "NOT_A_KIND").resolvedKind())
    }

    @Test
    fun `countdown is not yearly`() {
        assertFalse(tpl("倒计时", LifeTemplateKind.COUNTDOWN.name).isYearlyTemplate())
    }

    @Test
    fun `every seed template has a non blank kind`() {
        // 漏写 kind 的模板会因为 isYearlyTemplate 兜底到名字判断而静默退化，
        // 所以这里直接把「种子数据不能有空语义」钉成断言。
        LifeTemplateSeed.all().forEach { t ->
            assertTrue("模板「${t.name}」缺少 kind", t.kind.isNotBlank())
        }
    }

    @Test
    fun `seed has nineteen templates covering all categories`() {
        val all = LifeTemplateSeed.all()
        assertEquals(19, all.size)
        assertEquals(8, all.count { it.category == "PLAN" })
        assertEquals(4, all.count { it.category == "TIME" })
        assertEquals(7, all.count { it.category == "RECORD" })
        // sortOrder 不能重复，否则面板顺序不稳定
        assertEquals(all.size, all.map { it.sortOrder }.toSet().size)
    }

    @Test
    fun `seed names are unique`() {
        // 同步逻辑按名字对齐内置模板，重名会让后一条被当成已存在而永远插不进去。
        val names = LifeTemplateSeed.all().map { it.name }
        assertEquals(names.size, names.toSet().size)
    }
}

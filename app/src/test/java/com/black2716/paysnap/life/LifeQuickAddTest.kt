/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeQuickAddTest.kt
 * 说明: 快速添加的字段定位与缺失必填判断
 */

package com.black2716.paysnap.life

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 快速添加的纯逻辑测试。
 *
 * 这两条规则以前写在 Composable 里，只能靠手点验证，而手点很难覆盖
 * 「模板字段 key 不是 title」和「有多个必填项」这两条分支。
 * 抽成纯函数后可以直接测。
 */
class LifeQuickAddTest {

    private fun field(
        key: String,
        label: String,
        required: Boolean = false,
        role: LifeFieldRole = LifeFieldRole.PLAIN
    ) = LifeFieldConfig(key = key, label = label, type = LifeFieldType.TEXT, required = required, role = role)

    // ---------- 标题字段定位 ----------

    /** 内置模板用 "title" 作 key。 */
    @Test
    fun `finds title field by role`() {
        val fields = listOf(
            field("title", "要做的事", required = true, role = LifeFieldRole.TITLE),
            field("due", "截止日期")
        )
        assertEquals("title", LifeQuickAdd.titleKey(fields))
    }

    /**
     * 自建模板的 key 是生成的时间戳（f1699...），不是 "title"。
     *
     * 这是真实踩过的 bug：旧实现硬编码 mapOf("title" to text)，
     * 自建模板的记录存进去后标题为空 —— 用户看不到自己刚写的内容。
     */
    @Test
    fun `finds title field when key is generated`() {
        val fields = listOf(
            field("f1699000000000", "名称", required = true, role = LifeFieldRole.TITLE),
            field("f1699000000001", "备注")
        )
        assertEquals("f1699000000000", LifeQuickAdd.titleKey(fields))
    }

    /** 没有声明 TITLE 角色时退化为第一个字段，不让用户白写一次。 */
    @Test
    fun `falls back to first field when no title role`() {
        val fields = listOf(field("a", "甲"), field("b", "乙"))
        assertEquals("a", LifeQuickAdd.titleKey(fields))
    }

    @Test
    fun `returns null for empty fields`() {
        assertEquals(null, LifeQuickAdd.titleKey(emptyList()))
    }

    // ---------- 缺失必填 ----------

    /** 待办只有一个必填项（标题），快速添加正好填了它，不该再提示。 */
    @Test
    fun `no missing when only required field is the title`() {
        val fields = listOf(
            field("title", "要做的事", required = true, role = LifeFieldRole.TITLE),
            field("done", "已完成"),
            field("due", "截止日期")
        )
        assertTrue(LifeQuickAdd.missingRequired(fields, "title").isEmpty())
    }

    /** 存钱计划有「计划名称」和「目标金额」两个必填，快速添加只填了名称。 */
    @Test
    fun `reports missing non-title required fields`() {
        val fields = listOf(
            field("title", "计划名称", required = true, role = LifeFieldRole.TITLE),
            field("target", "目标金额", required = true),
            field("note", "备注")
        )
        assertEquals(listOf("目标金额"), LifeQuickAdd.missingRequired(fields, "title"))
    }

    /** 多个必填都缺时按字段顺序全部列出。 */
    @Test
    fun `reports all missing in order`() {
        val fields = listOf(
            field("title", "事件", required = true, role = LifeFieldRole.TITLE),
            field("target", "目标日期", required = true),
            field("place", "地点", required = true)
        )
        assertEquals(
            listOf("目标日期", "地点"),
            LifeQuickAdd.missingRequired(fields, "title")
        )
    }
}

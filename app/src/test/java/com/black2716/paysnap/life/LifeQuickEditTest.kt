/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeQuickEditTest.kt
 * 说明: 快捷编辑字段筛选与单键改写的单元测试
 */

package com.black2716.paysnap.life

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LifeQuickEditTest {

    private fun f(
        key: String,
        type: LifeFieldType,
        role: LifeFieldRole = LifeFieldRole.PLAIN,
        derived: LifeDerivedKind? = null
    ) = LifeFieldConfig(key = key, label = key, type = type, role = role, derived = derived)

    @Test
    fun `评分开关选项数字都可快捷改`() {
        val fields = listOf(
            f("r", LifeFieldType.RATING),
            f("b", LifeFieldType.BOOLEAN),
            f("s", LifeFieldType.SELECT),
            f("m", LifeFieldType.MONEY),
            f("n", LifeFieldType.NUMBER)
        )
        assertEquals(listOf("r", "b", "s", "m", "n"), LifeQuickEdit.editable(fields).map { it.key })
    }

    @Test
    fun `文本与多选不进快捷编辑`() {
        val fields = listOf(
            f("t", LifeFieldType.TEXT),
            f("ms", LifeFieldType.MULTI_SELECT),
            f("r", LifeFieldType.RATING)
        )
        assertEquals(listOf("r"), LifeQuickEdit.editable(fields).map { it.key })
    }

    @Test
    fun `派生字段排除`() {
        // 派生值不入库：允许在列表上"改"一个算出来的值，改完就丢，
        // 用户会以为改成功了
        val fields = listOf(
            f("d", LifeFieldType.NUMBER, derived = LifeDerivedKind.REMAINING),
            f("n", LifeFieldType.NUMBER)
        )
        assertEquals(listOf("n"), LifeQuickEdit.editable(fields).map { it.key })
    }

    @Test
    fun `完成字段排最前`() {
        val fields = listOf(
            f("n", LifeFieldType.NUMBER),
            f("done", LifeFieldType.BOOLEAN, role = LifeFieldRole.DONE),
            f("r", LifeFieldType.RATING)
        )
        assertEquals("done", LifeQuickEdit.editable(fields).first().key)
    }

    @Test
    fun `改一个键不动其他键`() {
        val before = mapOf("a" to "1", "b" to "2")
        val after = LifeQuickEdit.patch(before, "b", "9")
        assertEquals(mapOf("a" to "1", "b" to "9"), after)
        // 原 map 不能被改：调用方可能还在用它
        assertEquals(mapOf("a" to "1", "b" to "2"), before)
    }

    @Test
    fun `改不存在的键是纯新增`() {
        val after = LifeQuickEdit.patch(mapOf("a" to "1"), "c", "3")
        assertEquals(mapOf("a" to "1", "c" to "3"), after)
    }

    @Test
    fun `空字段列表返回空`() {
        assertTrue(LifeQuickEdit.editable(emptyList()).isEmpty())
    }
}

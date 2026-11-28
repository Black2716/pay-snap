package com.black2716.paysnap.life

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 字段级统计聚合。
 *
 * 重点：金额按分、评分按星分布、完成率只认 DONE 角色、
 * 以及「没有值就不要产出」——统计页堆一堆 0 比空着更糟。
 */
class LifeFieldStatsTest {

    private fun money(key: String, label: String = "金额") =
        LifeFieldConfig(key, label, LifeFieldType.MONEY)

    private fun rating(key: String, label: String = "心情") =
        LifeFieldConfig(key, label, LifeFieldType.RATING)

    private fun doneField(key: String = "done") =
        LifeFieldConfig(key, "已完成", LifeFieldType.BOOLEAN, role = LifeFieldRole.DONE)

    private fun select(key: String, label: String, options: List<String>) =
        LifeFieldConfig(key, label, LifeFieldType.SELECT, options = options)

    @Test
    fun `空输入不产出任何统计`() {
        assertTrue(LifeFieldStats.aggregate(emptyList(), emptyList()).isEmpty)
        val tpl = LifeFieldStats.Template(1, "存钱计划", listOf(money("saved")))
        assertTrue(LifeFieldStats.aggregate(listOf(tpl), emptyList()).isEmpty)
    }

    @Test
    fun `金额按分累加`() {
        val tpl = LifeFieldStats.Template(1, "存钱计划", listOf(money("saved", "已存金额")))
        val recs = listOf(
            LifeFieldStats.Input(1, mapOf("saved" to "120000")),
            LifeFieldStats.Input(1, mapOf("saved" to "80000"))
        )
        val r = LifeFieldStats.aggregate(listOf(tpl), recs)
        assertEquals(1, r.money.size)
        assertEquals(200000L, r.money.single().cents)
        assertEquals("已存金额", r.money.single().label)
    }

    @Test
    fun `金额全为 0 时不产出`() {
        val tpl = LifeFieldStats.Template(1, "存钱计划", listOf(money("saved")))
        val recs = listOf(LifeFieldStats.Input(1, mapOf("saved" to "0")))
        assertTrue(LifeFieldStats.aggregate(listOf(tpl), recs).isEmpty)
    }

    @Test
    fun `评分给出星分布与均值`() {
        val tpl = LifeFieldStats.Template(1, "心情", listOf(rating("mood")))
        val recs = listOf(
            LifeFieldStats.Input(1, mapOf("mood" to "5")),
            LifeFieldStats.Input(1, mapOf("mood" to "5")),
            LifeFieldStats.Input(1, mapOf("mood" to "3"))
        )
        val r = LifeFieldStats.aggregate(listOf(tpl), recs).ratings.single()
        // counts 下标 0 对应 1 星
        assertEquals(listOf(0, 0, 1, 0, 2), r.counts)
        assertEquals(3, r.total)
        assertEquals(4.333, r.average, 0.01)
    }

    @Test
    fun `完成率只统计 DONE 角色`() {
        val tpl = LifeFieldStats.Template(
            1, "待办",
            listOf(doneField(), LifeFieldConfig("flag", "其他布尔", LifeFieldType.BOOLEAN))
        )
        val recs = listOf(
            LifeFieldStats.Input(1, mapOf("done" to "true")),
            LifeFieldStats.Input(1, mapOf("done" to "false")),
            LifeFieldStats.Input(1, mapOf("done" to "true"))
        )
        val r = LifeFieldStats.aggregate(listOf(tpl), recs)
        // 只应有一条补全率（done），flag 那个 BOOLEAN 不算
        assertEquals(1, r.completions.size)
        val c = r.completions.single()
        assertEquals(2, c.done)
        assertEquals(3, c.total)
        assertEquals(66, c.percent)
    }

    @Test
    fun `选项按出现次数降序`() {
        val tpl = LifeFieldStats.Template(
            1, "待办", listOf(select("priority", "优先级", listOf("高", "中", "低")))
        )
        val recs = listOf(
            LifeFieldStats.Input(1, mapOf("priority" to "中")),
            LifeFieldStats.Input(1, mapOf("priority" to "高")),
            LifeFieldStats.Input(1, mapOf("priority" to "中"))
        )
        val o = LifeFieldStats.aggregate(listOf(tpl), recs).options.single()
        assertEquals(listOf("中" to 2, "高" to 1), o.items)
        assertEquals(3, o.total)
    }

    @Test
    fun `没有记录的模板不产出`() {
        val used = LifeFieldStats.Template(1, "存钱计划", listOf(money("saved")))
        val unused = LifeFieldStats.Template(2, "生日", listOf(money("gift")))
        val recs = listOf(LifeFieldStats.Input(1, mapOf("saved" to "5000")))
        val r = LifeFieldStats.aggregate(listOf(used, unused), recs)
        assertEquals(1, r.money.size)
        assertEquals("存钱计划", r.money.single().templateName)
    }

    @Test
    fun `同一模板多条记录各字段独立聚合`() {
        val tpl = LifeFieldStats.Template(
            1, "存钱计划",
            listOf(money("target", "目标金额"), money("saved", "已存金额"))
        )
        val recs = listOf(
            LifeFieldStats.Input(1, mapOf("target" to "100000", "saved" to "30000")),
            LifeFieldStats.Input(1, mapOf("target" to "50000", "saved" to "20000"))
        )
        val r = LifeFieldStats.aggregate(listOf(tpl), recs)
        assertEquals(2, r.money.size)
        // 按金额降序：目标 150000 > 已存 50000
        assertEquals(150000L, r.money[0].cents)
        assertEquals(50000L, r.money[1].cents)
    }
}

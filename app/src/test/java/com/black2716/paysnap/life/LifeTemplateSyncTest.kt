package com.black2716.paysnap.life

import com.black2716.paysnap.data.LifeTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 内置模板同步的决策测试。
 *
 * 重点钉住"装了旧版再升级"这条路径 —— 它在空库安装时永远走不到，
 * 却是「时间」分组曾经整个消失的原因。
 */
class LifeTemplateSyncTest {

    private fun tpl(
        id: Long,
        name: String,
        fields: String = "[]",
        builtIn: Boolean = true,
        enabled: Boolean = true,
        kind: String = "",
        sortOrder: Int = 0
    ) = LifeTemplate(
        id = id, name = name, category = "PLAN", icon = "x",
        fieldsConfig = fields, kind = kind, sortOrder = sortOrder,
        builtIn = builtIn, enabled = enabled
    )

    @Test
    fun `空库时全部插入`() {
        val seeded = listOf(tpl(0, "倒计时"), tpl(0, "生日"))
        val plan = LifeTemplateSync.plan(emptyList(), seeded)
        assertEquals(2, plan.toInsert.size)
        assertTrue(plan.toUpdate.isEmpty())
    }

    @Test
    fun `缺的内置模板要补插`() {
        // 老用户的库：只有 1.1.0 时代的模板，没有倒计时/生日
        val existing = listOf(tpl(1, "存钱计划"), tpl(2, "待办"))
        val seeded = listOf(
            tpl(0, "存钱计划"), tpl(0, "待办"),
            tpl(0, "倒计时"), tpl(0, "生日")
        )
        val plan = LifeTemplateSync.plan(existing, seeded)
        assertEquals(listOf("倒计时", "生日"), plan.toInsert.map { it.name })
        // 字段定义一样的两条不该被更新
        assertTrue(plan.toUpdate.isEmpty())
    }

    @Test
    fun `字段定义变了要更新且保留 enabled`() {
        val existing = listOf(tpl(7, "存钱计划", fields = "old", enabled = false))
        val seeded = listOf(tpl(0, "存钱计划", fields = "new"))
        val plan = LifeTemplateSync.plan(existing, seeded)
        assertTrue(plan.toInsert.isEmpty())
        assertEquals(1, plan.toUpdate.size)
        val upd = plan.toUpdate.single()
        assertEquals(7L, upd.id)                    // id 不变
        assertEquals("new", upd.fieldsConfig)       // 字段换新
        assertEquals(false, upd.enabled)            // 用户停用的开关不被重新打开
    }

    @Test
    fun `用户自建的同名模板不被覆盖`() {
        val existing = listOf(tpl(9, "倒计时", fields = "mine", builtIn = false))
        val seeded = listOf(tpl(0, "倒计时"))
        val plan = LifeTemplateSync.plan(existing, seeded)
        // 自建的不参与匹配 → 内置的那条被当成缺失而补插
        assertEquals(1, plan.toInsert.size)
        assertTrue(plan.toUpdate.isEmpty())
    }

    @Test
    fun `完全一致时无需任何操作`() {
        val existing = listOf(tpl(1, "存钱计划", fields = "same"))
        val seeded = listOf(tpl(0, "存钱计划", fields = "same"))
        val plan = LifeTemplateSync.plan(existing, seeded)
        assertTrue(plan.isEmpty)
    }

    @Test
    fun `老库里缺 kind 的内置模板要补上语义`() {
        // 1.3.0 及更早的库里没有 kind 列（迁移后是空串），
        // 只比 fieldsConfig 的话这条永远修不上，提醒会一直按名字猜。
        val existing = listOf(tpl(3, "生日", fields = "same", kind = ""))
        val seeded = listOf(tpl(0, "生日", fields = "same", kind = "BIRTHDAY"))
        val plan = LifeTemplateSync.plan(existing, seeded)
        assertTrue(plan.toInsert.isEmpty())
        assertEquals(1, plan.toUpdate.size)
        assertEquals("BIRTHDAY", plan.toUpdate.single().kind)
        assertEquals(3L, plan.toUpdate.single().id)
    }

    @Test
    fun `排序变化也要落库`() {
        // 1.4.0 给 19 个模板重排了 sortOrder，不落库的话面板顺序会新旧混乱。
        val existing = listOf(tpl(2, "待办", fields = "same", kind = "TODO", sortOrder = 1))
        val seeded = listOf(tpl(0, "待办", fields = "same", kind = "TODO", sortOrder = 2))
        val plan = LifeTemplateSync.plan(existing, seeded)
        assertEquals(2, plan.toUpdate.single().sortOrder)
    }
}

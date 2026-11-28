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
        enabled: Boolean = true
    ) = LifeTemplate(
        id = id, name = name, category = "PLAN", icon = "x",
        fieldsConfig = fields, builtIn = builtIn, enabled = enabled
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
}

/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeTemplateSeed.kt
 * 说明: 内置生活模板的种子数据
 */

package com.black2716.paysnap.life

import com.black2716.paysnap.data.LifeCategory
import com.black2716.paysnap.data.LifeTemplate

/**
 * 内置模板。
 *
 * 每种生活工具就是一条模板 + 一份字段配置；加新工具只需往这个列表里加一条，
 * 数据库结构、列表页、表单页、详情页都不用动。
 *
 * 六个模板覆盖三类：
 * - 计划：存钱计划、待办
 * - 时间：倒计时、生日
 * - 记录：打卡、心情
 */
object LifeTemplateSeed {

    /** 生成种子数据。已在库里的内置模板会被 IGNORE，不会重复插入。 */
    fun all(): List<LifeTemplate> = listOf(
        template(
            name = "存钱计划",
            category = LifeCategory.PLAN,
            icon = "savings",
            sortOrder = 0,
            fields = listOf(
                LifeFieldConfig("title", "计划名称", LifeFieldType.TEXT, required = true, showInCard = true, role = LifeFieldRole.TITLE),
                LifeFieldConfig("target", "目标金额", LifeFieldType.MONEY, required = true, progressTotal = true, role = LifeFieldRole.TARGET),
                LifeFieldConfig("saved", "已存金额", LifeFieldType.MONEY, progressPart = true, role = LifeFieldRole.ACTUAL),
                LifeFieldConfig("deadline", "截止日期", LifeFieldType.DATE, role = LifeFieldRole.DUE),
                LifeFieldConfig("note", "备注", LifeFieldType.TEXT, placeholder = "为什么要存这笔钱")
            )
        ),
        template(
            name = "待办",
            category = LifeCategory.PLAN,
            icon = "todo",
            sortOrder = 1,
            fields = listOf(
                LifeFieldConfig("title", "要做的事", LifeFieldType.TEXT, required = true, showInCard = true, role = LifeFieldRole.TITLE),
                LifeFieldConfig("done", "已完成", LifeFieldType.BOOLEAN, role = LifeFieldRole.DONE),
                LifeFieldConfig("due", "截止日期", LifeFieldType.DATE, showInCard = true, role = LifeFieldRole.DUE),
                LifeFieldConfig(
                    "priority", "优先级", LifeFieldType.SELECT,
                    options = listOf("高", "中", "低"), defaultValue = "中"
                )
            )
        ),
        template(
            name = "倒计时",
            category = LifeCategory.TIME,
            icon = "countdown",
            sortOrder = 2,
            fields = listOf(
                LifeFieldConfig("title", "事件", LifeFieldType.TEXT, required = true, showInCard = true, role = LifeFieldRole.TITLE),
                LifeFieldConfig("target", "目标日期", LifeFieldType.DATE, required = true, role = LifeFieldRole.DUE)
            )
        ),
        template(
            name = "生日",
            category = LifeCategory.TIME,
            icon = "birthday",
            sortOrder = 3,
            fields = listOf(
                LifeFieldConfig("title", "姓名", LifeFieldType.TEXT, required = true, showInCard = true, role = LifeFieldRole.TITLE),
                LifeFieldConfig("birthday", "生日", LifeFieldType.DATE, required = true, role = LifeFieldRole.DUE),
                LifeFieldConfig("note", "备注", LifeFieldType.TEXT, placeholder = "喜欢什么")
            )
        ),
        template(
            name = "打卡",
            category = LifeCategory.RECORD,
            icon = "checkin",
            sortOrder = 4,
            fields = listOf(
                LifeFieldConfig("title", "打卡项目", LifeFieldType.TEXT, required = true, showInCard = true, role = LifeFieldRole.TITLE),
                LifeFieldConfig("note", "今天的情况", LifeFieldType.TEXT, placeholder = "想记点什么")
            )
        ),
        template(
            name = "心情",
            category = LifeCategory.RECORD,
            icon = "mood",
            sortOrder = 5,
            fields = listOf(
                LifeFieldConfig("mood", "心情评分", LifeFieldType.RATING, required = true, showInCard = true, role = LifeFieldRole.TITLE),
                LifeFieldConfig("note", "发生了什么", LifeFieldType.TEXT, placeholder = "今天怎么样")
            )
        )
    )

    private fun template(
        name: String,
        category: LifeCategory,
        icon: String,
        sortOrder: Int,
        fields: List<LifeFieldConfig>
    ): LifeTemplate = LifeTemplate(
        name = name,
        category = category.name,
        icon = icon,
        fieldsConfig = LifeFieldCodec.encodeFields(fields),
        builtIn = true,
        enabled = true,
        sortOrder = sortOrder
    )
}

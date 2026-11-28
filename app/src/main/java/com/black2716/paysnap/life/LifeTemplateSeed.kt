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
 * 19 个模板覆盖三类：
 * - 计划：存钱计划、购物清单、待办、旅行计划、目标、阅读、学习、物品维护
 * - 时间：倒计时、正数日、生日、纪念日
 * - 记录：打卡、心情、日记、订阅、报表、专注、身体
 *
 * 字段只用 9 种类型（TEXT/NUMBER/MONEY/DATE/TIME/BOOLEAN/SELECT/MULTI_SELECT/RATING），
 * 这是刻意的取舍：PalmNote 有 34 种字段类型，但记账应用的用户不会为了记一件事
 * 先去搭一套字段。少而稳的类型 + 模板可选，比多而杂的类型库更接近真实使用。
 */
object LifeTemplateSeed {

    /** 生成种子数据。已在库里的内置模板会被同步逻辑按名字对齐，不会重复插入。 */
    fun all(): List<LifeTemplate> = listOf(
        // ---------- 计划 ----------
        template(
            name = "存钱计划",
            category = LifeCategory.PLAN,
            icon = "savings",
            kind = LifeTemplateKind.GOAL,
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
            name = "购物清单",
            category = LifeCategory.PLAN,
            icon = "shopping",
            kind = LifeTemplateKind.SHOPPING,
            sortOrder = 1,
            fields = listOf(
                LifeFieldConfig("title", "想买什么", LifeFieldType.TEXT, required = true, showInCard = true, role = LifeFieldRole.TITLE),
                LifeFieldConfig("price", "预算", LifeFieldType.MONEY),
                LifeFieldConfig("bought", "已买", LifeFieldType.BOOLEAN, role = LifeFieldRole.DONE),
                LifeFieldConfig("note", "备注", LifeFieldType.TEXT, placeholder = "型号、颜色、在哪看过")
            )
        ),
        template(
            name = "待办",
            category = LifeCategory.PLAN,
            icon = "todo",
            kind = LifeTemplateKind.TODO,
            sortOrder = 2,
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
            name = "旅行计划",
            category = LifeCategory.PLAN,
            icon = "flight",
            kind = LifeTemplateKind.TRAVEL,
            sortOrder = 3,
            fields = listOf(
                LifeFieldConfig("title", "去哪", LifeFieldType.TEXT, required = true, showInCard = true, role = LifeFieldRole.TITLE),
                LifeFieldConfig("start", "出发日期", LifeFieldType.DATE, showInCard = true, role = LifeFieldRole.DUE),
                LifeFieldConfig("budget", "预算", LifeFieldType.MONEY),
                LifeFieldConfig("note", "行程", LifeFieldType.TEXT, placeholder = "几天、住哪、和谁")
            )
        ),
        template(
            name = "目标",
            category = LifeCategory.PLAN,
            icon = "flag",
            kind = LifeTemplateKind.GOAL,
            sortOrder = 4,
            fields = listOf(
                LifeFieldConfig("title", "目标是什么", LifeFieldType.TEXT, required = true, showInCard = true, role = LifeFieldRole.TITLE),
                LifeFieldConfig("target", "目标值", LifeFieldType.NUMBER, required = true, progressTotal = true, role = LifeFieldRole.TARGET),
                LifeFieldConfig("current", "当前值", LifeFieldType.NUMBER, progressPart = true, role = LifeFieldRole.ACTUAL, unit = ""),
                LifeFieldConfig("deadline", "截止日期", LifeFieldType.DATE, role = LifeFieldRole.DUE),
                LifeFieldConfig("note", "为什么想做到", LifeFieldType.TEXT)
            )
        ),
        template(
            name = "阅读",
            category = LifeCategory.PLAN,
            icon = "reading",
            kind = LifeTemplateKind.READING,
            sortOrder = 5,
            fields = listOf(
                LifeFieldConfig("title", "书名", LifeFieldType.TEXT, required = true, showInCard = true, role = LifeFieldRole.TITLE),
                LifeFieldConfig("total", "总页数", LifeFieldType.NUMBER, required = true, progressTotal = true, role = LifeFieldRole.TARGET, unit = "页"),
                LifeFieldConfig("done", "已读页数", LifeFieldType.NUMBER, progressPart = true, role = LifeFieldRole.ACTUAL, unit = "页"),
                LifeFieldConfig("finished", "读完", LifeFieldType.BOOLEAN, role = LifeFieldRole.DONE),
                LifeFieldConfig("note", "想法", LifeFieldType.TEXT, placeholder = "读到哪了、想到什么")
            )
        ),
        template(
            name = "学习",
            category = LifeCategory.PLAN,
            icon = "study",
            kind = LifeTemplateKind.STUDY,
            sortOrder = 6,
            fields = listOf(
                LifeFieldConfig("title", "在学什么", LifeFieldType.TEXT, required = true, showInCard = true, role = LifeFieldRole.TITLE),
                LifeFieldConfig("hours", "累计时长", LifeFieldType.NUMBER, showInCard = true, unit = "小时"),
                LifeFieldConfig("done", "这一阶段完成", LifeFieldType.BOOLEAN, role = LifeFieldRole.DONE),
                LifeFieldConfig("note", "进度", LifeFieldType.TEXT, placeholder = "学到哪一章")
            )
        ),
        template(
            name = "物品维护",
            category = LifeCategory.PLAN,
            icon = "maintenance",
            kind = LifeTemplateKind.MAINTENANCE,
            sortOrder = 7,
            fields = listOf(
                LifeFieldConfig("title", "哪件东西", LifeFieldType.TEXT, required = true, showInCard = true, role = LifeFieldRole.TITLE),
                LifeFieldConfig("due", "下次维护", LifeFieldType.DATE, showInCard = true, role = LifeFieldRole.DUE),
                LifeFieldConfig("cost", "花费", LifeFieldType.MONEY),
                LifeFieldConfig("note", "做了什么", LifeFieldType.TEXT, placeholder = "换滤芯、保养、保修到期")
            )
        ),

        // ---------- 时间 ----------
        template(
            name = "倒计时",
            category = LifeCategory.TIME,
            icon = "countdown",
            kind = LifeTemplateKind.COUNTDOWN,
            sortOrder = 8,
            fields = listOf(
                LifeFieldConfig("title", "事件", LifeFieldType.TEXT, required = true, showInCard = true, role = LifeFieldRole.TITLE),
                LifeFieldConfig("target", "目标日期", LifeFieldType.DATE, required = true, role = LifeFieldRole.DUE)
            )
        ),
        template(
            name = "正数日",
            category = LifeCategory.TIME,
            icon = "countup",
            kind = LifeTemplateKind.COUNTUP,
            sortOrder = 9,
            fields = listOf(
                LifeFieldConfig("title", "从哪天开始", LifeFieldType.TEXT, required = true, showInCard = true, role = LifeFieldRole.TITLE),
                LifeFieldConfig("start", "起始日期", LifeFieldType.DATE, required = true, role = LifeFieldRole.DUE),
                LifeFieldConfig("note", "备注", LifeFieldType.TEXT, placeholder = "记下来是为了什么")
            )
        ),
        template(
            name = "生日",
            category = LifeCategory.TIME,
            icon = "birthday",
            kind = LifeTemplateKind.BIRTHDAY,
            sortOrder = 10,
            fields = listOf(
                LifeFieldConfig("title", "姓名", LifeFieldType.TEXT, required = true, showInCard = true, role = LifeFieldRole.TITLE),
                LifeFieldConfig("birthday", "生日", LifeFieldType.DATE, required = true, role = LifeFieldRole.DUE),
                LifeFieldConfig("note", "备注", LifeFieldType.TEXT, placeholder = "喜欢什么")
            )
        ),
        template(
            name = "纪念日",
            category = LifeCategory.TIME,
            icon = "anniversary",
            kind = LifeTemplateKind.ANNIVERSARY,
            sortOrder = 11,
            fields = listOf(
                LifeFieldConfig("title", "纪念什么", LifeFieldType.TEXT, required = true, showInCard = true, role = LifeFieldRole.TITLE),
                LifeFieldConfig("date", "那一天", LifeFieldType.DATE, required = true, role = LifeFieldRole.DUE),
                LifeFieldConfig("note", "备注", LifeFieldType.TEXT, placeholder = "怎么过")
            )
        ),

        // ---------- 记录 ----------
        template(
            name = "打卡",
            category = LifeCategory.RECORD,
            icon = "checkin",
            kind = LifeTemplateKind.HABIT,
            sortOrder = 12,
            fields = listOf(
                LifeFieldConfig("title", "打卡项目", LifeFieldType.TEXT, required = true, showInCard = true, role = LifeFieldRole.TITLE),
                LifeFieldConfig("note", "今天的情况", LifeFieldType.TEXT, placeholder = "想记点什么")
            )
        ),
        template(
            name = "心情",
            category = LifeCategory.RECORD,
            icon = "mood",
            kind = LifeTemplateKind.MOOD,
            sortOrder = 13,
            fields = listOf(
                LifeFieldConfig("mood", "心情评分", LifeFieldType.RATING, required = true, showInCard = true, role = LifeFieldRole.TITLE),
                LifeFieldConfig("note", "发生了什么", LifeFieldType.TEXT, placeholder = "今天怎么样")
            )
        ),
        template(
            name = "日记",
            category = LifeCategory.RECORD,
            icon = "journal",
            kind = LifeTemplateKind.JOURNAL,
            sortOrder = 14,
            fields = listOf(
                LifeFieldConfig("title", "今天", LifeFieldType.TEXT, required = true, showInCard = true, role = LifeFieldRole.TITLE),
                LifeFieldConfig("date", "日期", LifeFieldType.DATE, role = LifeFieldRole.DUE),
                LifeFieldConfig("content", "写了什么", LifeFieldType.TEXT, placeholder = "随手写几句")
            )
        ),
        template(
            name = "订阅",
            category = LifeCategory.RECORD,
            icon = "subscription",
            kind = LifeTemplateKind.SUBSCRIPTION,
            sortOrder = 15,
            fields = listOf(
                LifeFieldConfig("title", "订阅了什么", LifeFieldType.TEXT, required = true, showInCard = true, role = LifeFieldRole.TITLE),
                LifeFieldConfig("fee", "每期金额", LifeFieldType.MONEY, showInCard = true),
                LifeFieldConfig("cycle", "周期", LifeFieldType.SELECT, options = listOf("每月", "每季", "每年"), defaultValue = "每月"),
                LifeFieldConfig("next", "下次扣费", LifeFieldType.DATE, role = LifeFieldRole.DUE)
            )
        ),
        template(
            name = "报表",
            category = LifeCategory.RECORD,
            icon = "report",
            kind = LifeTemplateKind.REPORT,
            sortOrder = 16,
            fields = listOf(
                LifeFieldConfig("title", "哪个月", LifeFieldType.TEXT, required = true, showInCard = true, role = LifeFieldRole.TITLE),
                LifeFieldConfig("income", "收入", LifeFieldType.MONEY),
                LifeFieldConfig("expense", "支出", LifeFieldType.MONEY),
                LifeFieldConfig("note", "总结", LifeFieldType.TEXT, placeholder = "这个月钱都去哪了")
            )
        ),
        template(
            name = "专注",
            category = LifeCategory.RECORD,
            icon = "focus",
            kind = LifeTemplateKind.FOCUS,
            sortOrder = 17,
            fields = listOf(
                LifeFieldConfig("title", "专注什么", LifeFieldType.TEXT, required = true, showInCard = true, role = LifeFieldRole.TITLE),
                LifeFieldConfig("minutes", "时长", LifeFieldType.NUMBER, showInCard = true, unit = "分钟"),
                LifeFieldConfig("date", "日期", LifeFieldType.DATE, role = LifeFieldRole.DUE),
                LifeFieldConfig("note", "备注", LifeFieldType.TEXT, placeholder = "有没有被打断")
            )
        ),
        template(
            name = "身体",
            category = LifeCategory.RECORD,
            icon = "body",
            kind = LifeTemplateKind.BODY,
            sortOrder = 18,
            fields = listOf(
                LifeFieldConfig("title", "记录什么", LifeFieldType.TEXT, required = true, showInCard = true, role = LifeFieldRole.TITLE),
                LifeFieldConfig("weight", "体重", LifeFieldType.NUMBER, showInCard = true, unit = "kg"),
                LifeFieldConfig("date", "日期", LifeFieldType.DATE, role = LifeFieldRole.DUE),
                LifeFieldConfig("note", "备注", LifeFieldType.TEXT, placeholder = "睡眠、运动、不舒服的地方")
            )
        )
    )

    private fun template(
        name: String,
        category: LifeCategory,
        icon: String,
        kind: LifeTemplateKind,
        sortOrder: Int,
        fields: List<LifeFieldConfig>
    ): LifeTemplate = LifeTemplate(
        name = name,
        category = category.name,
        icon = icon,
        kind = kind.name,
        fieldsConfig = LifeFieldCodec.encodeFields(fields),
        builtIn = true,
        enabled = true,
        sortOrder = sortOrder
    )
}

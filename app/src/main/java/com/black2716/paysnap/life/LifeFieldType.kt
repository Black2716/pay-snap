/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeFieldType.kt
 * 说明: 生活模块的字段类型与契约定义
 */

package com.black2716.paysnap.life

/**
 * 字段类型。
 *
 * **红线：枚举名即存储名，只增不改不删。**
 * 改名会让历史记录里的 fieldsConfig 解析失败，用户数据看起来"消失"。
 *
 * 相比 PalmNote 的 34 种（含 4 派生、4 复合），这里只保留记账场景真正需要的 9 种。
 * 复合与派生物种（检查清单、表格、公式、连击…）用一个通用 TEXT 或独立派生计算覆盖。
 */
enum class LifeFieldType {
    TEXT,
    NUMBER,
    MONEY,
    DATE,
    TIME,
    BOOLEAN,
    SELECT,
    MULTI_SELECT,
    RATING
}

/** 输入控件形态。派生字段用 NONE（零输入）。 */
enum class LifeInputKind {
    TEXT_LINE,
    TEXT_MULTILINE,
    NUMBER,
    MONEY,
    DATE_PICKER,
    TIME_PICKER,
    TOGGLE,
    OPTION_CHIPS,
    STARS,
    NONE
}

/** 只读展示形态。 */
enum class LifeDisplayKind {
    TEXT,
    MONEY,
    NUMBER,
    DATE,
    TIME,
    BOOLEAN,
    CHIPS,
    STARS,
    PROGRESS
}

/**
 * 派生字段的类型。
 *
 * 派生值**不入库**：只在展示时用原始字段算出来。
 * 为什么：如果存进 values，原始字段一改就要回头同步，迟早不一致。
 */
enum class LifeDerivedKind {
    /** 剩余量：目标 - 已完成（存钱计划还差多少）。 */
    REMAINING,

    /** 已过天数 / 距今天数（生日、纪念日）。 */
    ELAPSED_DAYS,

    /** 连续天数（打卡）。 */
    STREAK,

    /** 完成百分比（含进度的记录）。 */
    PERCENT
}

/**
 * 字段的语义角色。
 *
 * 为什么需要它：光有类型（TEXT / DATE / BOOLEAN）不够 ——
 * 主页要回答「这件待办做完了吗」「什么时候到期」「卡片标题显示哪个字段」，
 * 这些都不能靠字段名硬编码（用户自建模板叫什么都有可能）。
 *
 * 把语义显式声明出来，主页看板、滑动完成、逾期判定就都只查角色，
 * 不需要认识任何具体模板。
 */
enum class LifeFieldRole {
    /** 卡片主标题。 */
    TITLE,

    /** 完成状态（BOOLEAN）。 */
    DONE,

    /** 截止 / 目标日期（DATE）。 */
    DUE,

    /** 进度分母（目标值）。 */
    TARGET,

    /** 进度分子（当前值）。 */
    ACTUAL,

    /** 其他普通字段。 */
    PLAIN
}

/**
 * 单个字段的定义（存进 LifeTemplate.fieldsConfig 的 JSON 里）。
 *
 * 所有字段都有默认值 —— 保证以后加键时，旧的 fieldsConfig 仍然能读出来。
 */
data class LifeFieldConfig(
    val key: String,
    val label: String,
    val type: LifeFieldType,
    val required: Boolean = false,
    val defaultValue: String = "",
    val options: List<String> = emptyList(),
    val placeholder: String = "",
    val unit: String = "",
    /** 在列表卡片上显示这个字段的值。 */
    val showInCard: Boolean = false,
    /** 参与进度计算：作为分子（已完成）。 */
    val progressPart: Boolean = false,
    /** 参与进度计算：作为分母（目标）。 */
    val progressTotal: Boolean = false,
    /** 派生计算（不存值）。 */
    val derived: LifeDerivedKind? = null,
    /** 语义角色。主页看板、滑动完成、逾期判定都只认角色，不认字段名。 */
    val role: LifeFieldRole = LifeFieldRole.PLAIN
)

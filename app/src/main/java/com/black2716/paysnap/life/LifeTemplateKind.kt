/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeTemplateKind.kt
 * 说明: 模板的语义身份（持久化在 life_templates.kind 列）
 */

package com.black2716.paysnap.life

import com.black2716.paysnap.data.LifeTemplate

/**
 * 模板的语义身份。
 *
 * 为什么必须有这一列：早先「生日要不要按每年重复」是靠模板名 contains("生日") 判断的。
 * 那是错的 —— 用户把「生日」改名成「老妈生日提醒」之后就整年不再提醒，
 * 而且用户自建一个叫「生日」的普通倒计时会被无辜地按年重复。
 * PalmNote 也踩过同一个坑（它们的注释写着「图标可被用户改，语义不能靠 icon 字符串判断」），
 * 修法一样：把语义单独存一列，名字与图标都只是展示。
 *
 * 枚举名即存储名，只增不改不删 —— 老库里存的字符串要能一直被认出来。
 */
enum class LifeTemplateKind {

    /** 没有特定语义的通用模板（用户自建的都是这个）。 */
    GENERIC,

    /** 习惯打卡。 */
    HABIT,

    /** 专注计时。 */
    FOCUS,

    /** 待办。 */
    TODO,

    /** 有目标值与当前值的推进型记录（存钱、目标、阅读）。 */
    GOAL,

    /** 数着还有多少天。 */
    COUNTDOWN,

    /** 数着已经过了多少天。 */
    COUNTUP,

    /** 生日，每年重复。 */
    BIRTHDAY,

    /** 纪念日，每年重复。 */
    ANNIVERSARY,

    /** 阅读（页数为目标值）。 */
    READING,

    JOURNAL,
    MOOD,
    STUDY,
    TRAVEL,
    SHOPPING,
    SUBSCRIPTION,
    REPORT,
    BODY,
    MAINTENANCE;

    /**
     * 这条模板的日期要不要按每年重复处理。
     *
     * 只有生日与纪念日：它们存的是「第一次发生的那天」（出生日、结婚日），
     * 而真正要提醒的是每年的同一天。倒计时/正数日存的就是那一个具体日期，不重复。
     */
    val isYearly: Boolean get() = this == BIRTHDAY || this == ANNIVERSARY
}

/**
 * 读出模板的语义身份。
 *
 * 库里的列是字符串（枚举名），历史数据或被手改过的数据可能认不出来，
 * 这时退回 [LifeTemplateKind.GENERIC] 而不是抛异常 —— 一条模板语义不明
 * 不该让整个生活页打不开。
 */
fun LifeTemplate.resolvedKind(): LifeTemplateKind {
    if (kind.isBlank()) return LifeTemplateKind.GENERIC
    return LifeTemplateKind.entries.firstOrNull { it.name == kind } ?: LifeTemplateKind.GENERIC
}

/**
 * 这条模板的日期是否每年重复。
 *
 * 有语义的模板（内置的生日/纪念日）直接看 kind；用户自建的模板 kind 是 GENERIC，
 * 此时才回落到按名字猜 —— 这是为了兼容「用户自己建一个叫生日的模板」这种旧习惯，
 * 属于兜底而不是主判据。
 */
fun LifeTemplate.isYearlyTemplate(): Boolean {
    // 只有「老数据」才按名字猜：1.4.0 之前建的行 kind 是空串。
    // 显式的 GENERIC（1.4.0 起自建模板都会写这个值）说明用户亲手建了一个
    // 没有语义的模板，哪怕它正好叫「生日」也不该被按年重复。
    if (kind.isBlank()) return LifeReminder.isYearly(name)
    return resolvedKind().isYearly
}

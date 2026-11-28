/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeFieldContract.kt
 * 说明: 字段契约表——四种渲染分派的唯一真源
 */

package com.black2716.paysnap.life

/**
 * 字段契约表。
 *
 * 这是从 PalmNote 借鉴来最有价值的一条设计：**一张表决定四种行为** ——
 * 输入用什么控件、只读怎么展示、卡片上显示什么、能不能聚合统计。
 *
 * 收益很实际：以前加一个字段要在「表单 / 详情 / 卡片 / 统计」四处各写一个 when 分支，
 * 漏一处就出现「表单能填、详情不显示」这种哑 bug。现在四处全部查这张表，
 * 未声明的类型在编译期就不存在。
 *
 * 注意：本文件是按我方 9 种字段独立实现的，不含 PalmNote 的源码。
 */
object LifeFieldContract {

    /**
     * 取某类型的契约。
     *
     * 每个已知类型都有明确条目；[LifeFieldType.entries] 全覆盖由单测兜底，
     * 所以这里不需要 else 分支（新增枚举会编译失败，提醒补契约）。
     */
    fun of(type: LifeFieldType): Contract = when (type) {
        LifeFieldType.TEXT -> Contract(LifeInputKind.TEXT_LINE, LifeDisplayKind.TEXT)
        LifeFieldType.NUMBER -> Contract(LifeInputKind.NUMBER, LifeDisplayKind.NUMBER)
        LifeFieldType.MONEY -> Contract(LifeInputKind.MONEY, LifeDisplayKind.MONEY)
        LifeFieldType.DATE -> Contract(LifeInputKind.DATE_PICKER, LifeDisplayKind.DATE)
        LifeFieldType.TIME -> Contract(LifeInputKind.TIME_PICKER, LifeDisplayKind.TIME)
        LifeFieldType.BOOLEAN -> Contract(LifeInputKind.TOGGLE, LifeDisplayKind.BOOLEAN)
        LifeFieldType.SELECT -> Contract(LifeInputKind.OPTION_CHIPS, LifeDisplayKind.CHIPS)
        LifeFieldType.MULTI_SELECT -> Contract(LifeInputKind.OPTION_CHIPS, LifeDisplayKind.CHIPS)
        LifeFieldType.RATING -> Contract(LifeInputKind.STARS, LifeDisplayKind.STARS)
    }

    /**
     * @param input 表单里用什么控件
     * @param display 只读时怎么展示
     */
    data class Contract(val input: LifeInputKind, val display: LifeDisplayKind)
}

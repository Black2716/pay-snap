/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeModels.kt
 * 说明: 生活模块的实体与枚举
 */

package com.black2716.paysnap.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 生活记录的分类。
 *
 * 借鉴自 PalmNote 的生活模块（GPLv3，仅借鉴设计思路，代码为独立实现），
 * 它把这 17 种生活工具归成「计划 / 时间 / 记录」三类。分类只影响列表页的分组标题，
 * 不参与任何逻辑判断 —— 这样以后加新类型不用改任何判断分支。
 */
enum class LifeCategory(val label: String) {
    PLAN("计划"),
    TIME("时间"),
    RECORD("记录")
}

/**
 * 记录模板。
 *
 * 核心设计：一种生活工具（存钱计划、倒计时…）不是一张表，而是**一条模板 + 一份字段配置**。
 * 加一种新工具 = 加一条模板数据，不动数据库结构。
 *
 * @param fieldsConfig 字段定义数组的 JSON，形如 [{"key":"target","label":"目标金额","type":"MONEY",...}]
 * @param kind 语义身份（LifeTemplateKind 的枚举名）。**不能用名字或 icon 推断语义** ——
 *   用户把「生日」改名成「老妈生日」后就不该整年不提醒，自建一个叫「生日」的倒计时
 *   也不该被按年重复。老库这一列是空串，读取走 resolvedKind() 回落 GENERIC。
 * @param builtIn 内置模板（可停用不可删），用户自建模板可删
 */
@Entity(tableName = "life_templates")
data class LifeTemplate(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val category: String,
    val icon: String,
    val fieldsConfig: String,
    val kind: String = "",
    val builtIn: Boolean = false,
    val enabled: Boolean = true,
    val sortOrder: Int = 0
)

/**
 * 一条生活记录。
 *
 * @param values 字段值的 JSON，键是模板里的 field key，形如 {"target":300000,"saved":120000}
 * @param occurredAt 业务时间（记账日/目标日/打卡日），用于日历与月度回顾。
 *   **不要用 createdAt 做统计** —— 它只表示这条数据什么时候被录入。
 */
@Entity(
    tableName = "life_records",
    indices = [Index("templateId"), Index("occurredAt")]
)
data class LifeRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val templateId: Long,
    val values: String,
    val occurredAt: Long,
    val createdAt: Long = System.currentTimeMillis()
)

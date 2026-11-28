package com.black2716.paysnap.life

/**
 * 字段级统计。
 *
 * 为什么需要这个：原来的统计页只数**记录条数** —— 近 7 天柱状、12 周热力、
 * 模板占比，全是 `dates.count`。于是「存钱计划」看不出攒了多少钱，
 * 「心情」看不出心情好不好，「打卡」看不出完成率 —— 页面在动，
 * 但没有一条信息是用户真正想知道的。
 *
 * 这里把「从字段值里算什么」抽成纯函数：
 * 不碰 Compose、不碰 Room，只吃「模板字段定义 + 记录值」，
 * 所以能直接单测。统计页只负责画。
 */
object LifeFieldStats {

    /** 一条记录的最小输入：属于哪个模板、字段值是什么。 */
    data class Input(val templateId: Long, val values: Map<String, String>)

    /** 模板的最小输入：id、显示名、字段定义。 */
    data class Template(val id: Long, val name: String, val fields: List<LifeFieldConfig>)

    /** 金额累计。cents 为单位，与记账模块一致，避免浮点误差。 */
    data class MoneySum(val templateName: String, val label: String, val cents: Long)

    /** 数值累计。 */
    data class NumberSum(val templateName: String, val label: String, val total: Double, val unit: String)

    /** 评分分布。counts 下标 0 对应 1 星。 */
    data class Rating(val templateName: String, val label: String, val counts: List<Int>) {
        val total: Int get() = counts.sum()
        val average: Double get() = if (total == 0) 0.0 else
            counts.withIndex().sumOf { (i, c) -> (i + 1) * c }.toDouble() / total
    }

    /** 选项分布。按出现次数降序。 */
    data class Options(val templateName: String, val label: String, val items: List<Pair<String, Int>>) {
        val total: Int get() = items.sumOf { it.second }
    }

    /** 完成率：只认 role == DONE 的布尔字段。 */
    data class Completion(val templateName: String, val done: Int, val total: Int) {
        val percent: Int get() = if (total == 0) 0 else done * 100 / total
    }

    data class Result(
        val money: List<MoneySum> = emptyList(),
        val numbers: List<NumberSum> = emptyList(),
        val ratings: List<Rating> = emptyList(),
        val options: List<Options> = emptyList(),
        val completions: List<Completion> = emptyList()
    ) {
        val isEmpty: Boolean
            get() = money.isEmpty() && numbers.isEmpty() && ratings.isEmpty() &&
                options.isEmpty() && completions.isEmpty()
    }

    /**
     * 聚合。
     *
     * 只在「该模板确实有这类字段」且「至少一条记录填了非空值」时产出，
     * 否则统计页会堆满一堆 0 —— 那比没有更糟，用户会以为数据丢了。
     */
    fun aggregate(templates: List<Template>, records: List<Input>): Result {
        if (templates.isEmpty() || records.isEmpty()) return Result()

        val byTemplate = records.groupBy { it.templateId }
        val money = mutableListOf<MoneySum>()
        val numbers = mutableListOf<NumberSum>()
        val ratings = mutableListOf<Rating>()
        val options = mutableListOf<Options>()
        val completions = mutableListOf<Completion>()

        templates.forEach { tpl ->
            val rows = byTemplate[tpl.id].orEmpty()
            if (rows.isEmpty()) return@forEach

            tpl.fields.forEach { field ->
                when (field.type) {
                    LifeFieldType.MONEY -> {
                        val cents = rows.sumOf { it.values[field.key]?.toLongOrNull() ?: 0L }
                        if (cents != 0L) money += MoneySum(tpl.name, field.label, cents)
                    }

                    LifeFieldType.NUMBER -> {
                        val vals = rows.mapNotNull { it.values[field.key]?.toDoubleOrNull() }
                        if (vals.isNotEmpty()) {
                            numbers += NumberSum(tpl.name, field.label, vals.sum(), field.unit)
                        }
                    }

                    LifeFieldType.RATING -> {
                        val vals = rows.mapNotNull { it.values[field.key]?.toIntOrNull() }
                            .filter { it in 1..5 }
                        if (vals.isNotEmpty()) {
                            val counts = (1..5).map { star -> vals.count { it == star } }
                            ratings += Rating(tpl.name, field.label, counts)
                        }
                    }

                    LifeFieldType.SELECT -> {
                        val vals = rows.mapNotNull { it.values[field.key]?.takeIf { v -> v.isNotBlank() } }
                        if (vals.isNotEmpty()) {
                            val items = vals.groupingBy { it }.eachCount()
                                .toList().sortedByDescending { it.second }
                            // 多选存的是拼接串，这里只按整体值分组，不拆项：
                            // 拆项会让"高,中"和"高"变成两条独立统计，反而更乱
                            options += Options(tpl.name, field.label, items)
                        }
                    }

                    LifeFieldType.BOOLEAN -> {
                        if (field.role != LifeFieldRole.DONE) return@forEach
                        val flags = rows.map { it.values[field.key] == "true" }
                        if (rows.isNotEmpty()) {
                            completions += Completion(tpl.name, flags.count { it }, rows.size)
                        }
                    }

                    else -> Unit
                }
            }
        }

        return Result(
            money = money.sortedByDescending { it.cents },
            numbers = numbers.sortedByDescending { it.total },
            ratings = ratings,
            options = options.sortedByDescending { it.total },
            completions = completions
        )
    }
}

package com.black2716.paysnap.life

import com.black2716.paysnap.data.LifeTemplate

/**
 * 内置模板与既有库的同步决策。
 *
 * 抽成纯函数是因为这里踩过一个只有真机才暴露的坑：
 * 早先 sync 只做 update 不做 insert，于是 1.2.0 新增的「倒计时 / 生日」
 * 永远进不了老用户的库 —— 模板面板里「时间」分组整个消失，
 * 用户根本不知道有这两个功能。而这条分支在空库安装时永远走不到，
 * 只有"装了旧版再升级"才会触发，靠手动验证极难覆盖。
 *
 * 现在把决策从 ViewModel + Room 里剥出来，用单测钉死。
 */
object LifeTemplateSync {

    /** 同步计划：要新插入的、要改写字段定义的。 */
    data class Plan(
        val toInsert: List<LifeTemplate>,
        val toUpdate: List<LifeTemplate>
    ) {
        val isEmpty: Boolean get() = toInsert.isEmpty() && toUpdate.isEmpty()
    }

    /**
     * 计算同步计划。
     *
     * 规则：
     * - 库为空 → 全部插入；
     * - 库里缺某个内置模板 → 补插（这是曾经缺失的那条）；
     * - 字段定义变了 → 只换 fieldsConfig，**保留 id 与 enabled**，
     *   用户主动停用过的内置模板不该因为一次数据升级被重新打开；
     * - 用户自建模板不参与匹配，也不会被覆盖。
     */
    fun plan(existing: List<LifeTemplate>, seeded: List<LifeTemplate>): Plan {
        if (existing.isEmpty()) {
            return Plan(toInsert = seeded, toUpdate = emptyList())
        }
        // 只拿内置模板建索引：用户自建的同名模板不参与，避免误覆盖
        val byName = existing.filter { it.builtIn }.associateBy { it.name }
        val toInsert = mutableListOf<LifeTemplate>()
        val toUpdate = mutableListOf<LifeTemplate>()
        seeded.forEach { fresh ->
            val old = byName[fresh.name]
            when {
                old == null -> toInsert += fresh
                old.fieldsConfig != fresh.fieldsConfig || old.kind != fresh.kind ||
                    old.sortOrder != fresh.sortOrder ->
                    // 字段、语义、排序任一不同都要落库：只比字段的话，
                    // 1.4.0 给老模板补的 kind 永远进不了老用户的库（提醒会继续按名字猜）。
                    toUpdate += old.copy(
                        fieldsConfig = fresh.fieldsConfig,
                        kind = fresh.kind,
                        sortOrder = fresh.sortOrder
                    )
            }
        }
        return Plan(toInsert = toInsert, toUpdate = toUpdate)
    }
}

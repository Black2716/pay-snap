/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeViewModel.kt
 * 说明: 生活模块的界面状态
 */

package com.black2716.paysnap.ui.life

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.black2716.paysnap.data.LifeDao
import com.black2716.paysnap.data.LifeRecord
import com.black2716.paysnap.data.LifeTemplate
import com.black2716.paysnap.life.LifeFieldCodec
import com.black2716.paysnap.life.LifeFieldConfig
import com.black2716.paysnap.life.LifeTemplateKind
import com.black2716.paysnap.life.LifeTemplateSeed
import com.black2716.paysnap.life.LifeTemplateSync
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 生活模块界面状态。
 *
 * 与账目 ViewModel 分开：生活模块是独立功能域，混进 AppViewModel
 * 会让那个已经很大的类更难读，也会让生活模块的测试被迫初始化账目依赖。
 */
class LifeViewModel(private val dao: LifeDao) : ViewModel() {

    /** 模板列表（含解析后的字段配置，避免每次渲染都解析 JSON）。 */
    data class TemplateUi(val template: LifeTemplate, val fields: List<LifeFieldConfig>)

    data class RecordUi(val record: LifeRecord, val fields: List<LifeFieldConfig>)

    private val templatesFlow = dao.observeTemplates()

    /** 首页数据：按类别分组的模板 + 最近记录。 */
    val templates: StateFlow<List<TemplateUi>> = templatesFlow
        .combine(dao.observeRecords()) { tpls, recs ->
            val byId = recs.groupBy { it.templateId }
            tpls.map { t ->
                TemplateUi(t, LifeFieldCodec.decodeFields(t.fieldsConfig))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val records: StateFlow<List<RecordUi>> = combine(templatesFlow, dao.observeRecords()) { tpls, recs ->
        val fieldMap = tpls.associate { it.id to LifeFieldCodec.decodeFields(it.fieldsConfig) }
        recs.map { r -> RecordUi(r, fieldMap[r.templateId].orEmpty()) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    fun clearMessage() { _message.value = null }

    /** 供界面提示一句话（与 AppViewModel 的 Snackbar 通道分开，互不干扰）。 */
    fun showMessage(text: String) { _message.value = text }

    init {
        seedOrSync()
    }

    /**
     * 播种 / 同步内置模板。
     *
     * 两种情形：
     * 1. **库为空** —— 插入全部内置模板；
     * 2. **库里已有内置模板，但字段配置过时** —— 用最新种子覆盖 fieldsConfig。
     *
     * 第 2 条是踩坑后补的：1.1.0 的用户库里躺着没有 role 标记的旧模板，
     * 而"只在空库时播种"意味着新加的字段语义永远不会生效 ——
     * 表现就是卡片标题显示模板名而不是用户填的内容。
     *
     * 只更新 fieldsConfig，**不动用户自建模板，也不动 enabled 开关**：
     * 用户停用过的内置模板不该因为一次数据升级被重新打开。
     */
    private fun seedOrSync() {
        viewModelScope.launch {
            runCatching {
                val existing = dao.allTemplates()
                // 决策逻辑在 LifeTemplateSync 里，有单测覆盖 ——
                // 这里只负责落库。空库/补插/字段升级三种情形都由它判断。
                val plan = LifeTemplateSync.plan(existing, LifeTemplateSeed.all())
                if (plan.toInsert.isNotEmpty()) dao.insertTemplates(plan.toInsert)
                plan.toUpdate.forEach { dao.updateTemplate(it) }
            }.onFailure { _message.value = "初始化生活模板失败：${it.message}" }
        }
    }

    /** 新建一条记录。 */
    fun createRecord(templateId: Long, values: Map<String, String>, occurredAt: Long) {
        viewModelScope.launch {
            runCatching {
                dao.insertRecord(
                    LifeRecord(
                        templateId = templateId,
                        values = LifeFieldCodec.encodeValues(values),
                        occurredAt = occurredAt
                    )
                )
            }.onFailure { _message.value = "保存失败：${it.message}" }
        }
    }

    fun updateRecord(record: LifeRecord, values: Map<String, String>, occurredAt: Long) {
        viewModelScope.launch {
            runCatching {
                dao.updateRecord(
                    record.copy(
                        values = LifeFieldCodec.encodeValues(values),
                        occurredAt = occurredAt
                    )
                )
            }.onFailure { _message.value = "更新失败：${it.message}" }
        }
    }

    /**
     * 删除记录。
     *
     * 没有做回收站：账目那边的删除也是硬删，这里保持一致，
     * 但界面层必须给二次确认或撤销 —— 否则误触就是永久丢失。
     */
    fun deleteRecord(id: Long) {
        viewModelScope.launch {
            runCatching { dao.deleteRecord(id) }
                .onFailure { _message.value = "删除失败：${it.message}" }
        }
    }

    /**
     * 切换一条记录的完成状态。
     *
     * 只改标了 role = DONE 的那个字段，其余值原样保留 ——
     * 不能重新序列化整个 map，否则以后加字段时旧值可能被默认值覆盖。
     */
    fun toggleDone(record: LifeRecord, fields: List<LifeFieldConfig>) {
        val doneField = fields.firstOrNull { it.role == com.black2716.paysnap.life.LifeFieldRole.DONE }
            ?: return
        viewModelScope.launch {
            runCatching {
                val values = LifeFieldCodec.decodeValues(record.values).toMutableMap()
                val next = values[doneField.key] != "true"
                values[doneField.key] = if (next) "true" else "false"
                dao.updateRecord(record.copy(values = LifeFieldCodec.encodeValues(values)))
            }.onFailure { _message.value = "更新失败：${it.message}" }
        }
    }

    // ---------- 模板管理 ----------

    /**
     * 新建自建模板。
     *
     * builtIn 固定为 false —— 内置模板由种子数据维护，
     * 允许用户"另存为自建"再改，但绝不把用户的改动写回内置模板。
     */
    fun createTemplate(
        name: String,
        category: String,
        fields: List<LifeFieldConfig>
    ) {
        if (name.isBlank() || fields.isEmpty()) {
            _message.value = "名称和至少一个字段是必需的"
            return
        }
        viewModelScope.launch {
            runCatching {
                dao.insertTemplate(
                    LifeTemplate(
                        name = name.trim(),
                        category = category,
                        icon = "custom",
                        fieldsConfig = LifeFieldCodec.encodeFields(fields),
                        // 自建模板没有语义身份，显式写 GENERIC 而不是留空：
                        // 空串会被当成「1.4.0 之前的老数据」去按名字猜语义，
                        // 于是自建一个叫「生日」的模板会被误判成每年重复。
                        kind = LifeTemplateKind.GENERIC.name,
                        builtIn = false,
                        enabled = true,
                        // 排在所有内置模板之后
                        sortOrder = 100 + (dao.templateCount())
                    )
                )
            }.onFailure { _message.value = "创建失败：${it.message}" }
        }
    }

    /** 修改模板的字段配置（内置模板也可改字段，但保留 builtIn 标记）。 */
    fun updateTemplateFields(template: LifeTemplate, fields: List<LifeFieldConfig>) {
        viewModelScope.launch {
            runCatching {
                dao.updateTemplate(template.copy(fieldsConfig = LifeFieldCodec.encodeFields(fields)))
            }.onFailure { _message.value = "保存失败：${it.message}" }
        }
    }

    /**
     * 删除模板。
     *
     * 只有自建模板可删；删模板**不删它的记录** ——
     * 记录失去了模板会变成孤儿（详情页显示"记录不存在"），
     * 所以界面必须先确认该模板下没有记录。这里再挡一次。
     */
    fun deleteTemplate(template: LifeTemplate) {
        if (template.builtIn) {
            _message.value = "内置模板不可删除"
            return
        }
        viewModelScope.launch {
            runCatching {
                val count = dao.recordsOfTemplate(template.id).size
                if (count > 0) {
                    _message.value = "这个模板下还有 $count 条记录，先删记录再删模板"
                } else {
                    dao.deleteCustomTemplate(template.id)
                }
            }.onFailure { _message.value = "删除失败：${it.message}" }
        }
    }

    /** 切换模板启用状态。 */
    fun toggleTemplate(template: LifeTemplate) {
        viewModelScope.launch {
            runCatching { dao.updateTemplate(template.copy(enabled = !template.enabled)) }
                .onFailure { _message.value = "操作失败：${it.message}" }
        }
    }

    /** 某模板的连续打卡天数（打卡类记录用）。 */
    suspend fun streakOf(templateId: Long, todayEpochDay: Long): Int {
        val days = runCatching { dao.recordsOfTemplate(templateId) }.getOrDefault(emptyList())
            .map { it.occurredAt / 86_400_000L }
        return com.black2716.paysnap.life.LifeDerived.streak(days, todayEpochDay)
    }
}

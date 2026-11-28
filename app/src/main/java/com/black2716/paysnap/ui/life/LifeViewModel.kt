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
import com.black2716.paysnap.life.LifeTemplateSeed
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
        seedIfEmpty()
    }

    /**
     * 首次启动播种内置模板。
     *
     * 用"库为空才播种"而不是"每次启动 upsert"：
     * 用户可能停用了某个内置模板，反复播种会把用户的关闭操作覆盖掉。
     */
    private fun seedIfEmpty() {
        viewModelScope.launch {
            runCatching {
                if (dao.templateCount() == 0) {
                    dao.insertTemplates(LifeTemplateSeed.all())
                }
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

    /** 某模板的连续打卡天数（打卡类记录用）。 */
    suspend fun streakOf(templateId: Long, todayEpochDay: Long): Int {
        val days = runCatching { dao.recordsOfTemplate(templateId) }.getOrDefault(emptyList())
            .map { it.occurredAt / 86_400_000L }
        return com.black2716.paysnap.life.LifeDerived.streak(days, todayEpochDay)
    }
}

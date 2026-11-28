/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeFieldCodec.kt
 * 说明: 模板字段配置与记录值的 JSON 编解码
 */

package com.black2716.paysnap.life

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 字段配置的可序列化形态。
 *
 * 为什么不直接给 [LifeFieldConfig] 加 @Serializable：
 * 领域模型用枚举 + 默认参数，序列化形态需要"宽松读、严格写" ——
 * 遇到不认识的字段类型或坏数据时要能**跳过这一条**而不是整份配置炸掉。
 * 分开之后，解析失败只会让那个字段消失，其余字段照常可用。
 */
@Serializable
private data class FieldConfigDto(
    val key: String,
    val label: String,
    val type: String,
    val required: Boolean = false,
    val defaultValue: String = "",
    val options: List<String> = emptyList(),
    val placeholder: String = "",
    val unit: String = "",
    @SerialName("showInCard") val showInCard: Boolean = false,
    @SerialName("progressPart") val progressPart: Boolean = false,
    @SerialName("progressTotal") val progressTotal: Boolean = false,
    val derived: String? = null,
    val role: String? = null
)

/**
 * 字段值编解码。
 *
 * 值统一用 String 存：JSON 里全是字符串，读取时按字段类型解析。
 * 好处是同一份 values 换了字段类型也不会解析失败（只影响那一个字段的展示）。
 */
object LifeFieldCodec {

    private val json = Json {
        ignoreUnknownKeys = true   // 读旧数据时不因新增键而失败
        encodeDefaults = false      // 不把默认值写进库，省空间也让差异清晰
        isLenient = true
    }

    /**
     * 解析模板的字段配置。
     *
     * 单条字段解析失败只丢那一条，不拖垮整份配置 ——
     * 用户手改过 JSON、或旧版本写入的类型被删除时都不会让模板彻底不可用。
     */
    fun decodeFields(raw: String): List<LifeFieldConfig> {
        if (raw.isBlank()) return emptyList()
        val dtos = runCatching {
            json.decodeFromString<List<FieldConfigDto>>(raw)
        }.getOrNull() ?: return emptyList()

        return dtos.mapNotNull { dto ->
            val type = LifeFieldType.entries.firstOrNull { it.name == dto.type } ?: return@mapNotNull null
            val derived = dto.derived?.let { name ->
                LifeDerivedKind.entries.firstOrNull { it.name == name }
            }
            val role = dto.role?.let { name ->
                LifeFieldRole.entries.firstOrNull { it.name == name }
            } ?: LifeFieldRole.PLAIN
            LifeFieldConfig(
                key = dto.key,
                label = dto.label,
                type = type,
                required = dto.required,
                defaultValue = dto.defaultValue,
                options = dto.options,
                placeholder = dto.placeholder,
                unit = dto.unit,
                showInCard = dto.showInCard,
                progressPart = dto.progressPart,
                progressTotal = dto.progressTotal,
                derived = derived,
                role = role
            )
        }
    }

    /** 把字段配置写回 JSON（内置模板种子数据用）。 */
    fun encodeFields(fields: List<LifeFieldConfig>): String = json.encodeToString(
        kotlinx.serialization.builtins.ListSerializer(FieldConfigDto.serializer()),
        fields.map { f ->
            FieldConfigDto(
                key = f.key, label = f.label, type = f.type.name,
                required = f.required, defaultValue = f.defaultValue,
                options = f.options, placeholder = f.placeholder, unit = f.unit,
                showInCard = f.showInCard, progressPart = f.progressPart,
                progressTotal = f.progressTotal, derived = f.derived?.name,
                role = if (f.role == LifeFieldRole.PLAIN) null else f.role.name
            )
        }
    )

    /** 解析一条记录的值。坏数据返回空 map，页面显示空值而不是崩溃。 */
    fun decodeValues(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val el = json.parseToJsonElement(raw)
            val obj = el as? kotlinx.serialization.json.JsonObject ?: return emptyMap()
            obj.mapValues { (_, v) ->
                (v as? kotlinx.serialization.json.JsonPrimitive)?.content ?: ""
            }
        }.getOrDefault(emptyMap())
    }

    /**
     * 写回记录值。
     *
     * 手工构造 JsonObject 而不是 encodeToString(Map)：
     * 后者要靠泛型推断出 MapSerializer<String, String>，在 Kotlin 2.0 + 该版本序列化库下
     * 表达式位置推断不出内联 serializer 的类型参数（实测编译失败）。
     * 这里只有 String→String，手写十几行反而更直白、也没有推断风险。
     */
    fun encodeValues(values: Map<String, String>): String {
        val obj = kotlinx.serialization.json.JsonObject(
            values.mapValues { (_, v) -> kotlinx.serialization.json.JsonPrimitive(v) }
        )
        return obj.toString()
    }
}

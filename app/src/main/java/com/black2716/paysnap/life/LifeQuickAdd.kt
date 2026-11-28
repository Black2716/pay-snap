/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeQuickAdd.kt
 * 说明: 快速添加的字段定位与缺失判断（纯函数）
 */

package com.black2716.paysnap.life

/**
 * 快速添加的纯逻辑。
 *
 * 从 Composable 里抽出来是为了可测：这两条规则各有分支，
 * 靠界面手点很难覆盖到「自建模板 key 不是 title」和「多个必填」。
 */
object LifeQuickAdd {

    /**
     * 找标题字段的 key。
     *
     * 优先按语义角色 TITLE 找，而不是硬编码 "title" ——
     * 自建模板的 key 是生成的时间戳，写死 "title" 会让标题落空。
     * 没有声明 TITLE 时退化为第一个字段。
     */
    fun titleKey(fields: List<LifeFieldConfig>): String? =
        fields.firstOrNull { it.role == LifeFieldRole.TITLE }?.key
            ?: fields.firstOrNull()?.key

    /**
     * 快速添加后仍为空的必填字段。
     *
     * 只填了标题，其余必填项还空着；静默存下去会产生
     * 「看起来记上了、实际缺数据」的记录，所以要告诉用户还差什么。
     */
    fun missingRequired(fields: List<LifeFieldConfig>, titleKey: String?): List<String> =
        fields
            .filter { it.required && it.key != titleKey }
            .map { it.label }
}

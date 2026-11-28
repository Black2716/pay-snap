/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeQuickEdit.kt
 * 说明: 内联快捷编辑的字段筛选与单键改写
 */

package com.black2716.paysnap.life

/**
 * 快捷编辑：不打开详情页，直接改卡片上的一个字段。
 *
 * 为什么需要它：一条待办打勾、一笔存钱改已存金额、一次打卡点星 ——
 * 这三类动作占了日常操作的大头，却都要点进详情、点编辑、找到字段、
 * 改完、返回。四步做完一件事，人就会懒得记。
 *
 * 为什么抽成纯函数：哪些字段配得上"一键改"是产品判断，不是 UI 细节；
 * 判断错了（比如把备注也塞进去）就得整套键盘输入重新实现一遍。
 * 放在这里可以单测钉死。
 */
object LifeQuickEdit {

    /**
     * 能从列表上直接改的字段。
     *
     * 入选条件：**控件本身就是一次点击或一次输入**。
     * - RATING：点星，天然一步；
     * - BOOLEAN：开关，天然一步；
     * - SELECT：选项 chip，天然一步；
     * - MONEY / NUMBER：数字键盘，两步（弹层 + 数字），但比进详情快得多。
     *
     * 排除条件：
     * - 派生字段（[LifeFieldConfig.derived] 非空）：值不入库，改了也存不下来；
     * - TEXT / MULTI_SELECT：要在弹层里放多行输入框，弹层就不再"快"了，
     *   这种情况本来就该去详情页。
     */
    fun editable(fields: List<LifeFieldConfig>): List<LifeFieldConfig> =
        fields.filter { f ->
            f.derived == null && when (f.type) {
                LifeFieldType.RATING,
                LifeFieldType.BOOLEAN,
                LifeFieldType.SELECT,
                LifeFieldType.MONEY,
                LifeFieldType.NUMBER -> true

                else -> false
            }
        }
            // 有 DONE 的排最前：完成/未完成是列表上最常改的一个值
            .sortedBy { if (it.role == LifeFieldRole.DONE) 0 else 1 }

    /**
     * 只改一个键，其余原样保留。
     *
     * 为什么不整体重新序列化：以后新增字段时，旧记录里不存在的键
     * 会被默认值填进去，等于用默认值覆盖了用户没填过的空。
     * 逐个键写回才是安全的最小改动。
     */
    fun patch(values: Map<String, String>, key: String, value: String): Map<String, String> =
        values.toMutableMap().apply { this[key] = value }
}

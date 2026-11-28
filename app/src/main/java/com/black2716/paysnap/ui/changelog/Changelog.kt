/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-01
 * 协议: Apache License 2.0
 *
 * 文件: Changelog.kt
 * 说明: 应用内更新日志数据
 */

package com.black2716.paysnap.ui.changelog

data class ChangelogEntry(
    val version: String,
    val date: String,
    val changes: List<String>
)

object Changelog {

    val entries = listOf(
        ChangelogEntry(
            version = "1.2.3",
            date = "2026-11-28",
            changes = listOf(
                "列表卡片右侧新增「改」：评分点星、待办打勾、优先级点选、金额数字直接改，不用再进详情页",
                "「改」只在模板真的有可快捷改的字段时出现，文字备注这类仍走详情页",
                "每改一个字段就立刻存一次，中途关掉弹层也不会白改"
            )
        ),
        ChangelogEntry(
            version = "1.2.2",
            date = "2026-11-28",
            changes = listOf(
                "统计页终于读字段了：金额累计、数值汇总、评分分布、完成率、选项占比",
                "金额按「分」累加不走浮点，目标与已存各自成行，不会看错",
                "评分为五档分布 + 均值，避免「全是 5 星」和「一半 1 星一半 5 星」看着一样",
                "完成率只认标记为「完成」的字段，其余布尔字段不掺进来"
            )
        ),
        ChangelogEntry(
            version = "1.2.1",
            date = "2026-11-28",
            changes = listOf(
                "修复：从旧版本升级后，内置模板「倒计时 / 生日」没有补进库里，" +
                    "模板管理页的「时间」分组整个消失",
                "模板同步逻辑抽成可测试的纯函数，新增 5 个单元测试覆盖升级路径"
            )
        ),
        ChangelogEntry(
            version = "1.2.0",
            date = "2026-11-28",
            changes = listOf(
                "生活模块：主页改为看板分区（逾期 / 今天 / 待安排 / 已完成）",
                "生活模块：左滑删除、右滑标记完成",
                "生活模块：新增月历视图与统计页（近 7 天、热力、占比、环比）",
                "生活模块：支持自建模板与字段编辑"
            )
        ),
        ChangelogEntry(
            version = "1.1.0",
            date = "2026-11-28",
            changes = listOf(
                "新增「生活」模块：存钱计划、待办、倒计时、生日、打卡、心情",
                "模板驱动：一种生活工具就是一条模板 + 一份字段配置，以后加工具不用升级数据库",
                "底部导航调整为五项：明细 / 生活 / 图表 / 资产 / 我的",
                "生活记录支持进度条与派生值（还差多少、已完成百分比、连续天数）"
            )
        ),
        ChangelogEntry(
            version = "1.0.11",
            date = "2026-11-28",
            changes = listOf(
                "修复短信自动记账在国产 ROM 上完全收不到广播的问题",
                "短信解析失败不再静默丢弃，可在诊断页看到原文与失败原因"
            )
        ),
        ChangelogEntry(
            version = "1.0.9",
            date = "2026-11-27",
            changes = listOf(
                "新增「无障碍悬浮窗」通道：国产 ROM 上不再受「后台弹出界面」限制",
                "悬浮窗挂载失败时 2.5 秒内自动退回通知，不再静默无反应",
                "设置页可直接跳转无障碍服务开关"
            )
        ),
        ChangelogEntry(
            version = "1.0.1",
            date = "2026-11-01",
            changes = listOf(
                "更换应用图标与欢迎页品牌形象",
                "支持导入钱迹等应用导出的 CSV / JSON 账单",
                "新增更新日志页面，检查更新与更新日志合并到同一入口",
                "导入账单时按名称匹配或新建分类和账户",
                "修正若干界面细节"
            )
        ),
        ChangelogEntry(
            version = "1.0.0",
            date = "2026-10-31",
            changes = listOf(
                "多账本、账户、分类与收支转账记录",
                "支付宝、微信账单导入，自动分类并按交易单号去重",
                "微信支付、支付宝通知监听与待确认账单",
                "月度汇总、分类环形图与近六个月趋势",
                "浅色、深色与跟随系统主题",
                "首次使用引导与多源检查更新"
            )
        )
    )
}

/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-10-31
 * 协议: Apache License 2.0
 *
 * 文件: NavRoutes.kt
 * 说明: 导航路由常量
 */

package com.black2716.paysnap.ui

/**
 * 路由常量。
 *
 * 原来 `"home"` / `"charts"` / `"assets"` / `"profile"` 等字符串同时出现在
 * PaysnapRoot 的 NavHost、底部栏选中判断和 QianBottomBar 的 tab 定义里，
 * 任一处拼错都会变成"点了没反应"且编译期无法发现。集中成常量后，
 * 新增页面只需在这里加一行，IDE 的重命名/跳转也能工作。
 */
object NavRoutes {
    const val HOME = "home"
    const val CHARTS = "charts"
    const val ASSETS = "assets"
    const val PROFILE = "profile"
    const val BOOKS = "books"
    const val CATEGORIES = "categories"
    const val IMPORT = "import"
    const val INBOX = "inbox"
    const val CHANGELOG = "changelog"

    /** 未识别通知诊断页，用于排查通知文案变体导致的漏记。 */
    const val DIAGNOSTICS = "diagnostics"

    /** 流水搜索与筛选。 */
    const val SEARCH = "search"

    /** 账目回收站。 */
    const val RECYCLE = "recycle"

    // ---------- 生活模块 ----------

    /** 生活模块首页（底部导航第 2 项）。 */
    const val LIFE = "life"

    /** 生活记录详情：只传 id，页面自己查库装配。 */
    const val LIFE_DETAIL = "life_detail?recordId={recordId}"
    const val ARG_LIFE_RECORD_ID = "recordId"

    /** 新建生活记录：按模板渲染表单。 */
    const val LIFE_CREATE = "life_create?templateId={templateId}"
    const val ARG_LIFE_TEMPLATE_ID = "templateId"

    /** 编辑生活记录：只传 id，页面自己查库装配。 */
    const val LIFE_EDIT = "life_edit?recordId={recordId}"

    /** 编辑页的记录 id 参数名。 */
    const val ARG_LIFE_EDIT_ID = "recordId"

    fun lifeEdit(recordId: Long): String = "life_edit?recordId=$recordId"

    /** 生活模块月度回顾（只读）。 */
    const val LIFE_REVIEW = "life_review"

    /** 生活模块月历视图。 */
    const val LIFE_CALENDAR = "life_calendar"

    /** 生活模块统计（趋势 / 热力 / 占比）。 */
    const val LIFE_STATS = "life_stats"

    /** 生活模板管理。 */
    const val LIFE_TEMPLATES = "life_templates"

    /** 模板字段编辑：templateId = 0 表示新建。 */
    const val LIFE_TEMPLATE_EDIT = "life_template_edit?templateId={templateId}"

    /** 编辑页的 templateId 参数名。与新建记录页同名但不同路由，复用同一个参数键即可。 */
    const val ARG_EDIT_TEMPLATE_ID = "templateId"

    fun lifeTemplateEdit(templateId: Long): String = "life_template_edit?templateId=$templateId"

    fun lifeDetail(recordId: Long): String = "life_detail?recordId=$recordId"
    fun lifeCreate(templateId: Long): String = "life_create?templateId=$templateId"

    /** 记一笔 / 编辑流水：`record?txnId=-1` 表示新增。 */
    const val RECORD = "record?txnId={txnId}"
    const val ARG_TXN_ID = "txnId"

    /** 新增流水用的哨兵 id，与导航参数默认值保持一致。 */
    const val NEW_TXN_ID = -1L

    /** 构造记账页路由；传 `null` 表示新增，传具体 id 表示编辑。 */
    fun record(txnId: Long? = null): String = "record?txnId=${txnId ?: NEW_TXN_ID}"

    /** 底部导航（根级页面）集合，用于决定是否显示底栏与系统导航栏内边距。 */
    /**
     * 底部导航的四个页签。
     *
     * 图表与资产不再是页签（四项更清爽），但仍在 [ROOT] 里 ——
     * 它们从首页跳进去，属于同一层级，进去后底栏应该继续显示，
     * 否则用户会以为"跳出了主界面"。
     */
    val TABS: Set<String> = setOf(HOME, LIFE, ASSETS, PROFILE)

    /** 根级页面：显示底栏并自行处理导航栏内边距。 */
    val ROOT: Set<String> = setOf(HOME, LIFE, CHARTS, ASSETS, PROFILE)
}

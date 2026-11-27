/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-10-31
 * 协议: Apache License 2.0
 *
 * 文件: AppInfo.kt
 * 说明: 应用作者、反馈邮箱与协议信息
 */

package com.black2716.paysnap

object AppInfo {
    /** 产品名。与 strings.xml 的 app_name 保持一致，改一处要同步另一处。 */
    const val PRODUCT_CN = "PaySnap"
    const val PRODUCT_EN = "PaySnap"

    const val AUTHOR_CN = "heziming"
    const val AUTHOR_EN = "heziming"
    const val EMAIL = "1426574204@qq.com"
    const val LICENSE = "Apache License 2.0"

    /**
     * 原始作者署名。
     *
     * 本项目基于 RainxButterfly / LightAccounting 二次开发，Apache-2.0 要求保留
     * 原始版权与署名。这段不要删，可以作为「关于」页的第二行展示。
     */
    const val ORIGINAL_AUTHOR = "星河一叶Roxy (StarLeaf·Roxy)"
    const val ORIGINAL_REPO = "https://github.com/RainxButterfly/LightAccounting"

    val author: String get() = "$AUTHOR_CN（$AUTHOR_EN）"
}

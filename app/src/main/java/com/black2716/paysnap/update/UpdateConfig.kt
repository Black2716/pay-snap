/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-10-31
 * 协议: Apache License 2.0
 *
 * 文件: UpdateConfig.kt
 * 说明: 更新仓库地址与国内镜像源配置
 */

package com.black2716.paysnap.update

object UpdateConfig {

    const val OWNER = "Black2716"
    const val REPO = "pay-snap"
    const val BRANCH = "main"

    /** jsDelivr 的 GitHub 内容源（主用）。 */
    private const val JSDELIVR_CDN = "https://cdn.jsdelivr.net/gh/"

    /** jsDelivr 的备用节点：Fastly 与 Gcore。 */
    private const val JSDELIVR_FASTLY = "https://fastly.jsdelivr.net/gh/"
    private const val JSDELIVR_GCORE = "https://gcore.jsdelivr.net/gh/"

    /** GitHub raw 的国内镜像前缀。 */
    private const val GITMIRROR_RAW = "https://raw.gitmirror.com/"
    private const val GH_PROXY = "https://gh-proxy.com/"

    /** GitHub 官方 raw，国内偶尔可达，作为最后一档回退。 */
    private const val GITHUB_RAW = "https://raw.githubusercontent.com/"

    /**
     * 更新清单（`update.json`）的读取顺序。
     *
     * 按国内可达性从高到低排列，`UpdateChecker` 会并发拉取全部地址，
     * 任意一个成功即用，因此顺序只影响"通常先命中谁"。
     */
    val manifestUrls: List<String> = listOf(
        "$JSDELIVR_CDN$OWNER/$REPO@$BRANCH/update.json",
        "$JSDELIVR_FASTLY$OWNER/$REPO@$BRANCH/update.json",
        "$JSDELIVR_GCORE$OWNER/$REPO@$BRANCH/update.json",
        "$GITMIRROR_RAW$OWNER/$REPO/$BRANCH/update.json",
        "$GH_PROXY$GITHUB_RAW$OWNER/$REPO/$BRANCH/update.json",
        "$GITHUB_RAW$OWNER/$REPO/$BRANCH/update.json"
    )

    /** APK 下载时套在 GitHub Release 直链前面的代理前缀，依次尝试。 */
    val downloadMirrorPrefixes: List<String> = listOf(
        GH_PROXY,
        "https://ghfast.top/",
        "https://github.moeyy.xyz/",
        "https://ghproxy.net/"
    )
}

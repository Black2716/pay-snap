/*
 * 轻账 - 本地记账应用
 *
 * 作者: StarLeaf·Roxy (星河一叶Roxy)
 * 邮箱: ck_xuv@vip.qq.com
 * 日期: 2026-10-31
 * 协议: Apache License 2.0
 *
 * 文件: build.gradle.kts
 * 说明: 根项目插件版本
 */

plugins {
    id("com.android.application") version "8.5.1" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
    id("com.google.devtools.ksp") version "2.0.21-1.0.28" apply false
    // 生活模块的变结构 JSON（模板字段配置 / 记录值）需要强类型序列化。
    // 版本跟随 Kotlin 2.0.21 的官方配套线。
    id("org.jetbrains.kotlin.plugin.serialization") version "2.0.21" apply false
}

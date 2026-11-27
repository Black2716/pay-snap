/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-10-31
 * 协议: Apache License 2.0
 *
 * 文件: DbMigrations.kt
 * 说明: 数据库迁移注册表（升级扩展点）
 */

package com.black2716.paysnap.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Room 迁移注册表。
 *
 * 这里是所有版本迁移的唯一落地位置。加字段的完整步骤：
 *
 * 1. 在 [com.black2716.paysnap.data.Models] 对应实体上加字段（必须给默认值）；
 * 2. 把 `AppDatabase` 的 `version` 加 1；
 * 3. 在下面追加一条 `Migration(旧版本, 新版本)` 并加进 [ALL]；
 * 4. 跑一次构建，把 `app/schemas/.../<新版本>.json` 一起提交。
 *
 * 之所以不做 `fallbackToDestructiveMigration()`：那会在版本变化时静默清空
 * 用户账本数据，对本地记账应用属于不可接受的损失。
 */
object DbMigrations {

    /**
     * v1 → v2：为「短信 + 通知双通道去重」增加交易单号列。
     *
     * 只加一列、且允许为空，因此不需要重建表：
     * - 老数据 refNo 为 NULL，去重时自动退化为时间窗口匹配；
     * - 唯一索引 (bookId, externalId) 未受影响，SQLite 视多个 NULL 为互不相同，
     *   所以历史记录不会因加列而冲突。
     */
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE txns ADD COLUMN refNo TEXT")
        }
    }

    /** 依次执行的迁移列表，按 from→to 顺序排列。 */
    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2)
}

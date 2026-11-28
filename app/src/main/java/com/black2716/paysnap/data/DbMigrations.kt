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

    /**
     * v2 → v3：新增生活模块的两张表。
     *
     * 纯新增、不动任何既有表，因此这是风险最低的一种迁移：
     * 用户账本数据一个字节都不会被碰；万一新表出问题，卸载重装新版本即可回到原状。
     *
     * 索引与 Room 生成的 schema 必须逐字一致（列名、类型、NOT NULL、默认值），
     * 否则 Room 会在启动时抛 "Migration didn't properly handle" 校验失败。
     */
    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `life_templates` (" +
                    "`id` INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, " +
                    "`name` TEXT NOT NULL, " +
                    "`category` TEXT NOT NULL, " +
                    "`icon` TEXT NOT NULL, " +
                    "`fieldsConfig` TEXT NOT NULL, " +
                    "`builtIn` INTEGER NOT NULL, " +
                    "`enabled` INTEGER NOT NULL, " +
                    "`sortOrder` INTEGER NOT NULL)"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `life_records` (" +
                    "`id` INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, " +
                    "`templateId` INTEGER NOT NULL, " +
                    "`values` TEXT NOT NULL, " +
                    "`occurredAt` INTEGER NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL)"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_life_records_templateId` ON `life_records` (`templateId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_life_records_occurredAt` ON `life_records` (`occurredAt`)")
        }
    }

    /**
     * v3 → v4：账目回收站，给流水加软删除时间戳。
     *
     * 只加一列、允许为空，不需要重建表：
     * - 老数据 deletedAt 为 NULL，语义正好是「没删过」，行为与升级前完全一致；
     * - 唯一索引 (bookId, externalId) 未受影响。
     *
     * 之所以不改成一整列 Boolean：以后要按删除时间做「保留 30 天」的清理策略，
     * 布尔列到时候还得再加一列，不如现在就带上时间。
     */
    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE txns ADD COLUMN deletedAt INTEGER")
        }
    }

    /** 依次执行的迁移列表，按 from→to 顺序排列。 */
    /**
     * v4 → v5：模板加语义列。
     *
     * 默认值是空串而不是 'GENERIC'，因为两者的含义不同：
     * 空串 = 「这行数据比 kind 列还老，语义未知」，读取时回落 GENERIC；
     * 显式 GENERIC = 「确认它是通用模板」。内置模板升级时会被种子数据覆写成真实语义，
     * 用户自建的模板保持空串，行为与升级前完全一致。
     */
    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE life_templates ADD COLUMN kind TEXT NOT NULL DEFAULT ''")
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
}

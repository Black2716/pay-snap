/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-10-31
 * 协议: Apache License 2.0
 *
 * 文件: AppDatabase.kt
 * 说明: Room 数据库定义
 */

package com.black2716.paysnap.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        Book::class, Account::class, Category::class, Txn::class,
        // 生活模块：模板与记录。两张新表，与账目数据完全不交叉。
        LifeTemplate::class, LifeRecord::class
    ],
    version = 3,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun accountDao(): AccountDao
    abstract fun categoryDao(): CategoryDao
    abstract fun txnDao(): TxnDao

    /** 生活模块。与账目 DAO 并列，互不引用。 */
    abstract fun lifeDao(): LifeDao

    companion object {
        /** 数据库文件名，导出/备份时会用到。 */
        const val NAME = "paysnap.db"

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, NAME)
                .addMigrations(*DbMigrations.ALL)
                .build()
    }
}

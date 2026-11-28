/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: LifeDao.kt
 * 说明: 生活模块的数据库访问
 */

package com.black2716.paysnap.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface LifeDao {

    // ---------- 模板 ----------

    @Query("SELECT * FROM life_templates WHERE enabled = 1 ORDER BY sortOrder ASC, id ASC")
    fun observeTemplates(): Flow<List<LifeTemplate>>

    @Query("SELECT * FROM life_templates ORDER BY sortOrder ASC, id ASC")
    suspend fun allTemplates(): List<LifeTemplate>

    @Query("SELECT * FROM life_templates WHERE id = :id LIMIT 1")
    suspend fun template(id: Long): LifeTemplate?

    @Query("SELECT COUNT(*) FROM life_templates")
    suspend fun templateCount(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTemplates(items: List<LifeTemplate>): List<Long>

    @Insert
    suspend fun insertTemplate(item: LifeTemplate): Long

    @Query("SELECT * FROM life_templates WHERE id = :id LIMIT 1")
    suspend fun templateById(id: Long): LifeTemplate?

    @Update
    suspend fun updateTemplate(item: LifeTemplate)

    @Query("DELETE FROM life_templates WHERE id = :id AND builtIn = 0")
    suspend fun deleteCustomTemplate(id: Long)

    // ---------- 记录 ----------

    @Query("SELECT * FROM life_records ORDER BY occurredAt DESC, id DESC")
    fun observeRecords(): Flow<List<LifeRecord>>

    /**
     * 一次性读全部记录。
     *
     * 提醒接收器活在广播里，没有可以收集 Flow 的界面生命周期；
     * 用 observeRecords() 拿首帧既别扭又要管订阅关闭。
     */
    @Query("SELECT * FROM life_records")
    suspend fun allRecordsOnce(): List<LifeRecord>

    @Query("SELECT * FROM life_records WHERE templateId = :templateId ORDER BY occurredAt DESC, id DESC")
    fun observeRecordsOfTemplate(templateId: Long): Flow<List<LifeRecord>>

    @Query("SELECT * FROM life_records WHERE templateId = :templateId ORDER BY occurredAt DESC, id DESC")
    suspend fun recordsOfTemplate(templateId: Long): List<LifeRecord>

    @Query("SELECT * FROM life_records WHERE id = :id LIMIT 1")
    suspend fun record(id: Long): LifeRecord?

    @Query("SELECT * FROM life_records WHERE occurredAt >= :from AND occurredAt < :to ORDER BY occurredAt DESC")
    suspend fun recordsBetween(from: Long, to: Long): List<LifeRecord>

    @Insert
    suspend fun insertRecord(item: LifeRecord): Long

    @Update
    suspend fun updateRecord(item: LifeRecord)

    @Query("DELETE FROM life_records WHERE id = :id")
    suspend fun deleteRecord(id: Long)
}

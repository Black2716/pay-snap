/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-10-31
 * 协议: Apache License 2.0
 *
 * 文件: Dao.kt
 * 说明: Room 数据访问接口
 */

package com.black2716.paysnap.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Query("SELECT * FROM books ORDER BY createdAt ASC")
    fun observeAll(): Flow<List<Book>>

    @Query("SELECT * FROM books ORDER BY createdAt ASC")
    suspend fun all(): List<Book>

    @Query("SELECT COUNT(*) FROM books")
    suspend fun count(): Int

    @Insert
    suspend fun insert(book: Book): Long

    @Update
    suspend fun update(book: Book)

    @Query("DELETE FROM books WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY sortOrder ASC, id ASC")
    fun observeAll(): Flow<List<Account>>

    @Query("SELECT * FROM accounts ORDER BY sortOrder ASC, id ASC")
    suspend fun all(): List<Account>

    @Query("SELECT * FROM accounts WHERE type = :type ORDER BY sortOrder ASC LIMIT 1")
    suspend fun firstByType(type: String): Account?

    @Insert
    suspend fun insert(account: Account): Long

    @Update
    suspend fun update(account: Account)

    @Query("DELETE FROM accounts WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY kind ASC, sortOrder ASC, id ASC")
    fun observeAll(): Flow<List<Category>>

    @Query("SELECT * FROM categories ORDER BY kind ASC, sortOrder ASC, id ASC")
    suspend fun all(): List<Category>

    @Query("SELECT * FROM categories WHERE name = :name AND kind = :kind LIMIT 1")
    suspend fun find(name: String, kind: String): Category?

    @Insert
    suspend fun insert(category: Category): Long

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface TxnDao {
    @Query(
        "SELECT * FROM txns WHERE bookId = :bookId AND status = 'CONFIRMED' " +
            "AND deletedAt IS NULL AND time >= :start AND time < :end ORDER BY time DESC, id DESC"
    )
    fun observeRange(bookId: Long, start: Long, end: Long): Flow<List<Txn>>

    @Query("SELECT * FROM txns WHERE status = 'PENDING' AND deletedAt IS NULL ORDER BY time DESC")
    fun observePending(): Flow<List<Txn>>

    @Query("SELECT * FROM txns WHERE id = :id")
    suspend fun byId(id: Long): Txn?

    /** 回收站里的流水不参与去重：删掉的一笔如果又入账，应该重新出现而不是被悄悄吞掉。 */
    @Query(
        "SELECT * FROM txns WHERE bookId = :bookId AND externalId = :externalId " +
            "AND deletedAt IS NULL LIMIT 1"
    )
    suspend fun findByExternalId(bookId: Long, externalId: String): Txn?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(txn: Txn): Long

    @Update
    suspend fun update(txn: Txn)

    @Delete
    suspend fun delete(txn: Txn)

    @Query("DELETE FROM txns WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM txns WHERE bookId = :bookId")
    suspend fun deleteByBook(bookId: Long)

    @Query(
        "SELECT COUNT(*) FROM txns WHERE deletedAt IS NULL " +
            "AND (accountId = :accountId OR toAccountId = :accountId)"
    )
    suspend fun countForAccount(accountId: Long): Int

    @Query("SELECT COUNT(*) FROM txns WHERE deletedAt IS NULL AND categoryId = :categoryId")
    suspend fun countForCategory(categoryId: Long): Int

    /**
     * 按交易单号查找已有流水（跨来源）。
     *
     * 去重的第一优先级：同一笔支付的短信与通知会带同一个单号，
     * 命中即说明已经入过账，不必再看时间窗口。
     */
    @Query(
        "SELECT * FROM txns WHERE bookId = :bookId AND refNo = :refNo " +
            "AND deletedAt IS NULL LIMIT 1"
    )
    suspend fun findByRefNo(bookId: Long, refNo: String): Txn?


    /**
     * 时间窗口内、同收支方向、同金额的最近一条流水。
     *
     * 短信与通知常常一条带单号一条不带，这时靠它兜底匹配。
     * 只比较 [TxnKind.EXPENSE] / [TxnKind.INCOME]，转账不参与跨通道去重。
     */
    @Query(
        "SELECT * FROM txns WHERE bookId = :bookId AND kind = :kind AND amount = :amount " +
            "AND deletedAt IS NULL AND time BETWEEN :start AND :end " +
            "ORDER BY ABS(time - :anchor) ASC LIMIT 1"
    )
    suspend fun findRecentMatching(
        bookId: Long,
        kind: String,
        amount: Long,
        start: Long,
        end: Long,
        anchor: Long
    ): Txn?

    /** 补充对方名称（仅当原值为空时）。 */
    @Query("UPDATE txns SET counterparty = :counterparty WHERE id = :id AND counterparty = ''")
    suspend fun fillCounterpartyIfBlank(id: Long, counterparty: String)

    /** 补充单号。 */
    @Query("UPDATE txns SET refNo = :refNo WHERE id = :id AND refNo IS NULL")
    suspend fun fillRefNoIfBlank(id: Long, refNo: String)

    @Query(
        "SELECT COUNT(*) FROM txns WHERE source = 'NOTIFICATION' AND accountId = :accountId " +
            "AND deletedAt IS NULL AND amount = :amount AND time >= :since"
    )
    suspend fun countRecentNotification(accountId: Long, amount: Long, since: Long): Int

    @Query(
        "SELECT accountId, SUM(delta) AS delta FROM (" +
            "SELECT accountId AS accountId, CASE WHEN kind = 'INCOME' THEN amount ELSE -amount END AS delta " +
            "FROM txns WHERE status = 'CONFIRMED' AND deletedAt IS NULL " +
            "AND kind IN ('EXPENSE', 'INCOME') " +
            "UNION ALL " +
            "SELECT accountId AS accountId, -amount AS delta FROM txns " +
            "WHERE status = 'CONFIRMED' AND deletedAt IS NULL AND kind = 'TRANSFER' " +
            "UNION ALL " +
            "SELECT toAccountId AS accountId, amount AS delta FROM txns " +
            "WHERE status = 'CONFIRMED' AND deletedAt IS NULL AND kind = 'TRANSFER' " +
            "AND toAccountId IS NOT NULL" +
            ") GROUP BY accountId"
    )
    fun observeAccountDeltas(): Flow<List<AccountDelta>>

    // ---- 回收站 ----
    //
    // 删除一律走 [softDelete]：给 deletedAt 打时间戳，行还在库里。
    // 上面的每一个查询都带 deletedAt IS NULL，所以被删的记录对所有
    // 正常界面（首页、图表、资产、统计、归类计数）彻底不可见。

    @Query("UPDATE txns SET deletedAt = :at WHERE id = :id")
    suspend fun softDelete(id: Long, at: Long)

    @Query("UPDATE txns SET deletedAt = NULL WHERE id = :id")
    suspend fun restore(id: Long)

    /** 回收站列表：最近删的排前面。 */
    @Query("SELECT * FROM txns WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun observeRecycled(): Flow<List<Txn>>

    /** 彻底删除一条。只在用户明确点「永久删除」时调用。 */
    @Query("DELETE FROM txns WHERE id = :id AND deletedAt IS NOT NULL")
    suspend fun purge(id: Long)

    @Query("DELETE FROM txns WHERE deletedAt IS NOT NULL")
    suspend fun purgeAllRecycled()

    @Query("SELECT COUNT(*) FROM txns WHERE deletedAt IS NOT NULL")
    suspend fun recycledCount(): Int

    // ---- 搜索 ----

    /**
     * 多条件筛选。
     *
     * 除了关键字以外的条件都可空，SQL 用 `:x IS NULL OR ...` 把「没选这个条件」
     * 和「选了这个值」区分开 —— 比拼 SQL 字符串安全，也不用为每种条件组合写一条 Query。
     *
     * keyword 同时匹配备注、对方名称、金额文本三个字段：用户找一笔账时可能记得
     * 「星巴克」，也可能只记得「38」。空串表示不按关键字过滤。
     */
    @Query(
        "SELECT * FROM txns WHERE bookId = :bookId AND deletedAt IS NULL " +
            "AND status = 'CONFIRMED' AND time >= :start AND time < :end " +
            "AND (:kind IS NULL OR kind = :kind) " +
            "AND (:accountId IS NULL OR accountId = :accountId OR toAccountId = :accountId) " +
            "AND (:categoryId IS NULL OR categoryId = :categoryId) " +
            "AND (:keyword = '' OR note LIKE :pattern " +
            "     OR counterparty LIKE :pattern OR CAST(amount AS TEXT) LIKE :pattern) " +
            "ORDER BY time DESC, id DESC"
    )
    fun search(
        bookId: Long,
        keyword: String,
        pattern: String,
        kind: String?,
        start: Long,
        end: Long,
        accountId: Long?,
        categoryId: Long?
    ): Flow<List<Txn>>

    /** 导出：与界面无关，直接拿列表（时间正序，导出文件从头读到尾顺）。 */
    @Query(
        "SELECT * FROM txns WHERE bookId = :bookId AND deletedAt IS NULL " +
            "AND status = 'CONFIRMED' AND time >= :start AND time < :end " +
            "ORDER BY time ASC, id ASC"
    )
    suspend fun listForExport(bookId: Long, start: Long, end: Long): List<Txn>
}

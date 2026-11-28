/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-10-31
 * 协议: Apache License 2.0
 *
 * 文件: Models.kt
 * 说明: 数据实体与类型转换器
 */

package com.black2716.paysnap.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter

/**
 * 账户类型。
 *
 * 新增值时不需要数据库迁移：Converters 用 valueOf 读取，旧库里不会出现该值，
 * 新值写进去也能正常读回。但**下面每处 when 都会因不穷尽而编译报错**，
 * 这正是改成枚举的收益 —— 编译器逼你把所有分支补齐。
 */
enum class AccountType { ALIPAY, WECHAT, UNIONPAY, BANK, CASH, OTHER }

enum class TxnKind { EXPENSE, INCOME, TRANSFER }

/**
 * 流水来源。
 *
 * SMS 与 NOTIFICATION 都属于「自动记账」通道，区别只在信息来源：
 * 前者读银行/支付短信，后者读支付通知。同一次支付两条通道可能都触发，
 * 由 [com.black2716.paysnap.ingest.IngestDeduplicator] 合并成一条。
 */
enum class TxnSource { MANUAL, IMPORT, NOTIFICATION, SMS }

enum class TxnStatus { CONFIRMED, PENDING }

@Entity(tableName = "books")
data class Book(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "accounts")
data class Account(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: AccountType,
    val initialBalance: Long = 0,
    val sortOrder: Int = 0
)

@Entity(tableName = "categories")
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val iconKey: String,
    val colorIndex: Int,
    val kind: TxnKind,
    val sortOrder: Int = 0,
    val isPreset: Boolean = false
)

@Entity(
    tableName = "txns",
    indices = [
        Index("bookId"),
        Index("accountId"),
        Index("time"),
        Index(value = ["bookId", "externalId"], unique = true)
    ]
)
data class Txn(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val accountId: Long,
    val toAccountId: Long? = null,
    val categoryId: Long? = null,
    val kind: TxnKind,
    val amount: Long,
    val time: Long,
    val note: String = "",
    val counterparty: String = "",
    val source: TxnSource = TxnSource.MANUAL,
    val status: TxnStatus = TxnStatus.CONFIRMED,
    val externalId: String? = null,
    /** 交易单号/流水号，来自短信或通知正文。去重时优先按它精确匹配。 */
    val refNo: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    /**
     * 移入回收站的时间戳，null = 没删。
     *
     * 用时间戳而不是布尔：界面上要显示「3 天前删的」，
     * 而且以后做「30 天后自动清理」不需要再加一列。
     *
     * 删除必须是软删除 —— 记账记录的删除多是手滑，
     * 硬删一次就永久丢账，对本地应用是不可接受的。
     */
    val deletedAt: Long? = null
)

data class AccountDelta(val accountId: Long, val delta: Long)

class Converters {
    @TypeConverter
    fun fromAccountType(value: AccountType): String = value.name

    @TypeConverter
    fun toAccountType(value: String): AccountType =
        runCatching { AccountType.valueOf(value) }.getOrDefault(AccountType.OTHER)

    @TypeConverter
    fun fromTxnKind(value: TxnKind): String = value.name

    @TypeConverter
    fun toTxnKind(value: String): TxnKind =
        runCatching { TxnKind.valueOf(value) }.getOrDefault(TxnKind.EXPENSE)

    @TypeConverter
    fun fromTxnSource(value: TxnSource): String = value.name

    @TypeConverter
    fun toTxnSource(value: String): TxnSource =
        runCatching { TxnSource.valueOf(value) }.getOrDefault(TxnSource.MANUAL)

    @TypeConverter
    fun fromTxnStatus(value: TxnStatus): String = value.name

    @TypeConverter
    fun toTxnStatus(value: String): TxnStatus =
        runCatching { TxnStatus.valueOf(value) }.getOrDefault(TxnStatus.CONFIRMED)
}

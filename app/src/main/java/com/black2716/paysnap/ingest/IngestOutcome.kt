/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: IngestOutcome.kt
 * 说明: 自动记账落库的结果
 */

package com.black2716.paysnap.data

import com.black2716.paysnap.data.AccountType

/**
 * [AppRepository.ingest] 的执行结果。
 *
 * 之所以要区分这么细：调用方（尤其是后续的悬浮窗）需要知道
 * 「该不该弹窗提示用户」——只有真正新增的才提示，补充或重复都不该打扰。
 */
sealed interface IngestOutcome {

    /** 新建了一条待确认流水。 */
    data class Inserted(val txnId: Long) : IngestOutcome

    /** 已有记录被补充（对方名称或单号），没有新增流水。 */
    data class Enriched(val txnId: Long) : IngestOutcome

    /** 完全重复，已存在同一条，无需处理。 */
    data class Duplicate(val existingId: Long) : IngestOutcome

    /** 还没有任何账本（正常情况下不会发生，种子数据会先建一个）。 */
    data object NoBook : IngestOutcome

    /** 没有对应类型的账户，无法决定钱从哪个账户出。 */
    data class NoAccount(val accountType: AccountType) : IngestOutcome
}

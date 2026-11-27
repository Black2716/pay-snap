/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-10-31
 * 协议: Apache License 2.0
 *
 * 文件: UiState.kt
 * 说明: 界面状态工具的公共约定（订阅超时、Flow 转 StateFlow）
 */

package com.black2716.paysnap.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/**
 * 界面层统一的 StateFlow 订阅超时（毫秒）。
 *
 * 原实现把 `SharingStarted.WhileSubscribed(5_000)` 直接写在 18 处 stateIn 调用里，
 * 调整超时需要在整份文件里逐个替换。这里集中成一个常量，
 * 语义与原值完全一致（5 秒无订阅者后停止上游收集）。
 */
const val UI_SUBSCRIBE_TIMEOUT_MS: Long = 5_000L

/**
 * 以界面约定把冷流提升为 StateFlow。
 *
 * 与 `flow.stateIn(scope, SharingStarted.WhileSubscribed(UI_SUBSCRIBE_TIMEOUT_MS), initial)`
 * 完全等价，只是把重复参数收拢到一处，避免每个页面状态都抄一遍。
 */
fun <T> Flow<T>.stateInUi(scope: CoroutineScope, initial: T): StateFlow<T> =
    stateIn(scope, SharingStarted.WhileSubscribed(UI_SUBSCRIBE_TIMEOUT_MS), initial)

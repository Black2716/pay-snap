/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: OverlayLifecycleOwner.kt
 * 说明: 供悬浮窗里的 ComposeView 使用的宿主
 */

package com.black2716.paysnap.overlay

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner

/**
 * 把 Compose 挂到 WindowManager 上时，必须自己提供这三样东西。
 *
 * ComposeView 内部会通过 `ViewTreeLifecycleOwner` / `ViewTreeViewModelStoreOwner` /
 * `ViewTreeSavedStateRegistryOwner` 向上查找宿主。平时这些由 Activity 提供，
 * 但悬浮窗里的 View 不属于任何 Activity，不补上就会抛
 * `IllegalStateException: ViewTreeLifecycleOwner not found from DecorView`。
 *
 * 三者缺一不可：少了 ViewModelStoreOwner，`rememberSaveable` / `viewModel()` 会崩；
 * 少了 SavedStateRegistryOwner，恢复状态时崩。
 */
class OverlayLifecycleOwner : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val appViewModelStore = ViewModelStore()

    init {
        // 顺序不能颠倒：先恢复状态，再进入 ON_CREATE，最后才能让 Compose 的
        // SavedStateRegistryOwner 生效。
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    /** 悬浮窗显示后调用，让 Compose 的组合与 effects 开始运行。 */
    fun start() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    /** 悬浮窗移除前调用，按序走完销毁流程并清空 ViewModelStore。 */
    fun destroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        appViewModelStore.clear()
    }

    override val lifecycle: Lifecycle get() = lifecycleRegistry

    override val viewModelStore: ViewModelStore get() = appViewModelStore

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry
}

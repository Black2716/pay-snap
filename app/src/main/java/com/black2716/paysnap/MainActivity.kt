/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-10-31
 * 协议: Apache License 2.0
 *
 * 文件: MainActivity.kt
 * 说明: 主界面入口
 */

package com.black2716.paysnap

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.black2716.paysnap.ui.PaysnapRoot

/**
 * 唯一 Activity。
 *
 * 悬浮窗的「改一下」会带 overlay_edit_txn_id 启动这里，因此需要把 id 透传给
 * Compose 根节点，由它导航到记账页。用 mutableStateOf 而不是只读一次：
 * Activity 已在栈里时再次收到 Intent 走 onNewIntent，界面必须能响应。
 */
class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_OVERLAY_EDIT_TXN_ID = "overlay_edit_txn_id"
    }

    private var overlayEditTxnId by mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        overlayEditTxnId = intent.editTxnIdOrNull()
        overlayEditTxnId?.let { android.util.Log.i("PaysnapNav", "created with overlay id=$it") }
        setContent {
            PaysnapRoot(
                overlayEditTxnId = overlayEditTxnId,
                onOverlayEditConsumed = { overlayEditTxnId = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // 必须 setIntent：否则后续 getIntent() 拿到的还是旧 Intent，
        // Activity 因配置变更重建时会丢掉这次带来的 id。
        setIntent(intent)
        val id = intent.editTxnIdOrNull() ?: return
        // 关键：若与当前值相同（比如连点两次同一条），Compose 的
        // LaunchedEffect 不会重新触发。先清空再加回，强制重放一次导航。
        overlayEditTxnId = null
        overlayEditTxnId = id
        android.util.Log.i("PaysnapNav", "overlay edit intent id=$id")
    }

    private fun Intent.editTxnIdOrNull(): Long? =
        getLongExtra(EXTRA_OVERLAY_EDIT_TXN_ID, -1L).takeIf { it > 0 }
}

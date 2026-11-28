/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-10-31
 * 协议: Apache License 2.0
 *
 * 文件: SettingsStore.kt
 * 说明: 本地偏好设置读写（主题、引导、当前账本）
 */

package com.black2716.paysnap.data

import android.content.Context
import android.content.SharedPreferences
import com.black2716.paysnap.ui.theme.ThemeMode

/**
 * PaySnap 的本地偏好设置。
 *
 * 原实现把 SharedPreferences 文件名和三个 key（`theme_mode`、`guide_done`、`book_id`）
 * 以字符串字面量散落在 AppViewModel 里。集中到这里后：
 * - 新增设置项只需要在这一个文件里加一个属性；
 * - key 拼写只有一处，不会再出现读 `book_id`、写 `bookId` 这类不一致。
 *
 * 存储位置与 key 名称沿用 `paysnap_ui`，旧版本用户升级后设置不丢。
 *（fork 改名后脚本会把它改成 `<你的包名>_ui`，与旧版共存时不会串数据。）
 */
class SettingsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    var themeMode: ThemeMode
        get() = ThemeMode.from(prefs.getString(KEY_THEME_MODE, null))
        set(value) {
            prefs.edit().putString(KEY_THEME_MODE, value.name).apply()
        }

    var guideDone: Boolean
        get() = prefs.getBoolean(KEY_GUIDE_DONE, false)
        set(value) {
            prefs.edit().putBoolean(KEY_GUIDE_DONE, value).apply()
        }

    /** 当前选中的账本 id，0 表示尚未选择。 */
    var bookId: Long
        get() = prefs.getLong(KEY_BOOK_ID, 0L)
        set(value) {
            prefs.edit().putLong(KEY_BOOK_ID, value).apply()
        }

    /**
     * 悬浮窗即时确认开关。
     *
     * 默认关闭：悬浮窗需要额外权限（SYSTEM_ALERT_WINDOW），且会在记账时突然盖住
     * 用户正在操作的界面。应该由用户主动打开，而不是装完就弹。
     */
    var popupEnabled: Boolean
        get() = prefs.getBoolean(KEY_POPUP_ENABLED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_POPUP_ENABLED, value).apply()
        }

    /**
     * 生活提醒开关（生日、纪念日、倒计时到期前一天发通知）。
     *
     * 默认关闭：定时通知属于「没被要求就别打扰」，
     * 而且没有通知权限的机型上它会静默失败，开着反而制造困惑。
     */
    var lifeReminderEnabled: Boolean
        get() = prefs.getBoolean(KEY_LIFE_REMINDER, false)
        set(value) {
            prefs.edit().putBoolean(KEY_LIFE_REMINDER, value).apply()
        }

    companion object {
        const val FILE_NAME = "paysnap_ui"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_GUIDE_DONE = "guide_done"
        private const val KEY_BOOK_ID = "book_id"
        private const val KEY_POPUP_ENABLED = "popup_enabled"
        private const val KEY_LIFE_REMINDER = "life_reminder_enabled"
    }
}

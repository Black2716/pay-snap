/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-10-31
 * 协议: Apache License 2.0
 *
 * 文件: ProfileScreen.kt
 * 说明: 我的页面
 */

package com.black2716.paysnap.ui.profile

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.black2716.paysnap.AppInfo
import com.black2716.paysnap.R
import com.black2716.paysnap.ui.AppViewModel
import com.black2716.paysnap.ui.changelog.Changelog
import com.black2716.paysnap.ui.components.AppCard
import com.black2716.paysnap.ui.components.GroupTitle
import com.black2716.paysnap.overlay.InstantPopupService
import com.black2716.paysnap.overlay.PopupAccessibilityService
import com.black2716.paysnap.overlay.OverlayPermissionHelper
import com.black2716.paysnap.util.KeepAliveHelper
import com.black2716.paysnap.ui.components.SettingsRow
import com.black2716.paysnap.ui.theme.AmberDeep
import com.black2716.paysnap.ui.theme.Danger
import com.black2716.paysnap.ui.theme.AmberSoft
import com.black2716.paysnap.ui.theme.Card
import com.black2716.paysnap.ui.theme.Ink
import com.black2716.paysnap.ui.theme.InkFaint
import com.black2716.paysnap.ui.theme.InkSoft
import com.black2716.paysnap.ui.theme.Line
import com.black2716.paysnap.ui.theme.ThemeMode
import com.black2716.paysnap.update.UpdateUiState

@Composable
fun ProfileScreen(
    viewModel: AppViewModel,
    onOpenBooks: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenInbox: () -> Unit,
    onOpenChangelog: () -> Unit,
    onOpenDiagnostics: () -> Unit = {},
    onOpenRecycle: () -> Unit = {},
    onOpenSearch: () -> Unit = {}
) {
    val book by viewModel.currentBook.collectAsStateWithLifecycle()
    val recycledCount by viewModel.recycledCount.collectAsStateWithLifecycle()
    val pendingCount by viewModel.pendingCount.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val currentChangelog = Changelog.entries.firstOrNull { it.version == viewModel.appVersion }
    val context = LocalContext.current
    var notificationEnabled by remember {
        mutableStateOf(viewModel.isNotificationAccessEnabled(context))
    }
    var smsEnabled by remember { mutableStateOf(viewModel.isSmsAccessEnabled(context)) }
    var popupEnabled by remember { mutableStateOf(viewModel.isPopupEnabled()) }
    // 无障碍通道是否可用。它不需要悬浮窗授权，是国产 ROM 上更稳的那条路。
    var accessibilityOn by remember { mutableStateOf(PopupAccessibilityService.isConnected()) }
    // 设置里开着、但服务没连上（MIUI 强停或覆盖安装后会这样）是截然不同的状态，
    // 必须分开显示，否则用户看到「已开启」却始终不弹。
    var accessibilityInSettings by remember {
        mutableStateOf(PopupAccessibilityService.isEnabledInSettings(context))
    }
    // 生活提醒（生日/纪念日/倒计时前一天）。默认关闭，属于「没被要求就别打扰」。
    var lifeReminder by remember { mutableStateOf(viewModel.isLifeReminderEnabled()) }
    var batteryOk by remember { mutableStateOf(KeepAliveHelper.isIgnoringBatteryOptimizations(context)) }
    var notifOk by remember { mutableStateOf(viewModel.areNotificationsEnabled(context)) }
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> notifOk = granted }
    val smsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> smsEnabled = granted }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationEnabled = viewModel.isNotificationAccessEnabled(context)
                smsEnabled = viewModel.isSmsAccessEnabled(context)
                popupEnabled = viewModel.isPopupEnabled()
                accessibilityOn = PopupAccessibilityService.isConnected()
                accessibilityInSettings = PopupAccessibilityService.isEnabledInSettings(context)
                batteryOk = KeepAliveHelper.isIgnoringBatteryOptimizations(context)
                notifOk = viewModel.areNotificationsEnabled(context)
                lifeReminder = viewModel.isLifeReminderEnabled()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var showAbout by remember { mutableStateOf(false) }
    var showTheme by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        item {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "我的",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = Ink
                )
                Spacer(Modifier.height(14.dp))
                AppCard(modifier = Modifier.clickable(onClick = onOpenBooks)) {
                    Row(
                        Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(AmberSoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = (book?.name ?: "账").take(1),
                                color = AmberDeep,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = book?.name ?: "日常账本",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Ink
                            )
                            Spacer(Modifier.height(2.dp))
                            Text("当前账本", fontSize = 11.sp, color = InkFaint)
                        }
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            null,
                            tint = InkFaint,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
                GroupTitle("记账")
                AppCard {
                    SettingsRow(
                        icon = Icons.Rounded.Search,
                        title = "搜索流水",
                        onClick = onOpenSearch
                    )
                    Divider()
                    SettingsRow(
                        icon = Icons.Rounded.DeleteOutline,
                        title = "回收站",
                        value = if (recycledCount > 0) "${recycledCount} 条" else null,
                        tint = if (recycledCount > 0) AmberDeep else InkSoft,
                        onClick = onOpenRecycle
                    )
                    Divider()
                    SettingsRow(
                        icon = Icons.AutoMirrored.Rounded.MenuBook,
                        title = "账本管理",
                        onClick = onOpenBooks
                    )
                    Divider()
                    SettingsRow(
                        icon = Icons.Rounded.Category,
                        title = "分类管理",
                        onClick = onOpenCategories
                    )
                    Divider()
                    SettingsRow(
                        icon = Icons.Rounded.UploadFile,
                        title = "账单导入",
                        value = "CSV / JSON",
                        tint = AmberDeep,
                        onClick = onOpenImport
                    )
                }
                Spacer(Modifier.height(20.dp))
                GroupTitle("生活")
                AppCard {
                    SettingsRow(
                        icon = Icons.AutoMirrored.Rounded.EventNote,
                        title = "到期提醒",
                        value = if (lifeReminder) "每天 8:00 · 点此测试" else "去开启",
                        tint = if (lifeReminder) AmberDeep else InkSoft,
                        onClick = {
                            val turningOn = !lifeReminder
                            // 关掉时直接撤闹钟；打开时先确认通知权限，
                            // 否则闹钟会按时响、通知却发不出来，用户只看到「设置了但没用」。
                            if (turningOn && !notifOk) {
                                viewModel.showMessage("请先允许通知，否则提醒发不出来")
                                if (android.os.Build.VERSION.SDK_INT >= 33) {
                                    notifLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    KeepAliveHelper.openNotificationSettings(context)
                                }
                            } else if (turningOn) {
                                viewModel.setLifeReminderEnabled(context, true)
                                lifeReminder = true
                            } else {
                                // 已开启时点一下 = 立刻按当前数据跑一次检查。
                                // 提醒这种东西「设了但不知道会不会响」是最糟的状态，
                                // 必须给用户一个当场能验证的按钮（和悬浮窗的「点此测试」同理）。
                                // 同 uid 发广播不受 exported=false 限制，不需要为此放开接收器。
                                runCatching {
                                    context.sendBroadcast(
                                        android.content.Intent(
                                            context,
                                            com.black2716.paysnap.life.LifeReminderReceiver::class.java
                                        ).setAction(com.black2716.paysnap.life.LifeReminderReceiver.ACTION_CHECK)
                                    )
                                    viewModel.showMessage("已检查一次；今天或明天没有到期的记录就不会有通知")
                                }.onFailure {
                                    viewModel.showMessage("测试失败：" + it.message)
                                }
                            }
                        }
                    )
                    Text(
                        text = "生日的，纪念日的，还有倒计时 —— 到期前一天早上 8 点提醒一次。\n" +
                            "手机重启后会自动重新排上；但如果在系统里强制停止了本应用，需要再打开一次应用。",
                        fontSize = 10.sp,
                        color = InkFaint,
                        lineHeight = 15.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                Spacer(Modifier.height(20.dp))
                GroupTitle("自动记账")
                AppCard {
                    SettingsRow(
                        icon = Icons.Rounded.NotificationsActive,
                        title = "通知自动记账",
                        value = if (notificationEnabled) "已开启" else "去开启",
                        tint = AmberDeep,
                        onClick = { openNotificationSettings(context) }
                    )
                    // 诚实告知限制：国产 ROM 会冻结后台进程，通知积压到打开 App 才送达。
                    // 不写这句的话，用户会以为「已开启」= 一定实时，反而更困惑。
                    Text(
                        text = "部分手机（如小米/OPPO/vivo）会限制后台运行，通知可能延迟到打开应用时才送达。若经常漏记，建议同时开启下方的短信自动记账。",
                        fontSize = 10.sp,
                        color = InkFaint,
                        lineHeight = 15.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                    Divider()
                    SettingsRow(
                        icon = Icons.Rounded.Sms,
                        title = "短信自动记账",
                        value = if (smsEnabled) "已开启" else "去开启",
                        tint = AmberDeep,
                        onClick = {
                            if (smsEnabled) {
                                smsEnabled = false
                            } else {
                                smsPermissionLauncher.launch(Manifest.permission.RECEIVE_SMS)
                            }
                        }
                    )
                    Divider()
                    SettingsRow(
                        icon = Icons.Rounded.PictureInPictureAlt,
                        title = "即时确认悬浮窗",
                        value = when {
                            popupEnabled -> "已开启 · 点此测试"
                            !OverlayPermissionHelper.canDrawOverlays(context) -> "需要悬浮窗权限"
                            else -> "去开启"
                        },
                        tint = AmberDeep,
                        onClick = {
                            if (!popupEnabled) {
                                if (!OverlayPermissionHelper.canDrawOverlays(context)) {
                                    // 没权限先去系统设置申请，回来 ON_RESUME 会刷新状态
                                    OverlayPermissionHelper.requestOverlayPermission(context)
                                } else {
                                    popupEnabled = viewModel.setPopupEnabled(context, true)
                                }
                            } else {
                                // 已开启时点一下 = 立即测试，用户能马上确认是否真的会弹。
                                // 必须反馈结果：服务起不来时若什么都不说，用户只会看到「点了没反应」，
                                // 分不清是权限、系统限制还是应用崩了。
                                val started = InstantPopupService.startTest(context)
                                if (!started) {
                                    viewModel.showMessage("测试失败：系统拒绝了悬浮窗服务，请检查通知权限后重试")
                                }
                            }
                        }
                    )
                    Divider()
                    SettingsRow(
                        icon = Icons.Rounded.Settings,
                        title = "无障碍悬浮窗（国产 ROM 更稳）",
                        value = when {
                            accessibilityOn -> "已开启"
                            accessibilityInSettings -> "已开启但未连接 · 点此重开"
                            else -> "去开启"
                        },
                        tint = AmberDeep,
                        onClick = {
                            // 无障碍服务只能由用户自己去系统设置打开，应用无权代开。
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }.onFailure {
                                viewModel.showMessage("打不开无障碍设置，请到 系统设置 → 无障碍 里找 PaySnap")
                            }
                        }
                    )
                    Divider()
                    SettingsRow(
                        icon = Icons.Rounded.NotificationsActive,
                        title = "允许通知",
                        value = if (notifOk) "已允许" else "必须开启",
                        tint = if (notifOk) AmberDeep else Danger,
                        onClick = {
                            if (!notifOk && android.os.Build.VERSION.SDK_INT >= 33) {
                                notifLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                KeepAliveHelper.openNotificationSettings(context)
                            }
                        }
                    )
                    Divider()
                    SettingsRow(
                        icon = Icons.Rounded.BatteryAlert,
                        title = "后台不被限制",
                        value = if (batteryOk) "已允许" else "去设置",
                        tint = if (batteryOk) AmberDeep else Danger,
                        onClick = {
                            if (batteryOk) {
                                KeepAliveHelper.openAppDetails(context)
                            } else {
                                KeepAliveHelper.requestIgnoreBatteryOptimizations(context)
                            }
                        }
                    )
                    Divider()
                    SettingsRow(
                        icon = Icons.Rounded.SearchOff,
                        title = "未识别通知",
                        value = "排查漏记",
                        tint = AmberDeep,
                        onClick = onOpenDiagnostics
                    )
                    Divider()
                    SettingsRow(
                        icon = Icons.Rounded.NotificationsNone,
                        title = "待确认账单",
                        value = if (pendingCount > 0) "$pendingCount 笔" else "无",
                        tint = if (pendingCount > 0) AmberDeep else InkSoft,
                        onClick = onOpenInbox
                    )
                    Text(
                        text = "开启后会读取微信支付、支付宝的付款通知，先进入待确认列表，确认后才计入账本。",
                        fontSize = 11.sp,
                        color = InkFaint,
                        lineHeight = 17.sp,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
                    )
                }
                Spacer(Modifier.height(20.dp))
                GroupTitle("外观")
                AppCard {
                    SettingsRow(
                        icon = Icons.Rounded.Palette,
                        title = "主题",
                        value = themeMode.label,
                        tint = AmberDeep,
                        onClick = { showTheme = true }
                    )
                    Divider()
                    SettingsRow(
                        icon = Icons.AutoMirrored.Rounded.MenuBook,
                        title = "使用引导",
                        onClick = viewModel::openGuide
                    )
                }
                Spacer(Modifier.height(20.dp))
                GroupTitle("其他")
                AppCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable { viewModel.checkForUpdates(true) }
                                .padding(start = 16.dp, end = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(AmberDeep.copy(alpha = 0.1f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.SystemUpdate,
                                    null,
                                    tint = AmberDeep,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "检查更新",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Ink
                                )
                                Text(
                                    text = when {
                                        updateState is UpdateUiState.Checking -> "检查中…"
                                        updateState is UpdateUiState.Available ||
                                            updateState is UpdateUiState.Downloading ||
                                            updateState is UpdateUiState.Ready -> "有新版本"
                                        else -> "v${viewModel.appVersion}"
                                    },
                                    fontSize = 10.sp,
                                    color = InkFaint
                                )
                            }
                        }

                        Box(
                            Modifier
                                .width(1.dp)
                                .height(28.dp)
                                .background(Line)
                        )

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable(onClick = onOpenChangelog)
                                .padding(start = 10.dp, end = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(InkSoft.copy(alpha = 0.1f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.History,
                                    null,
                                    tint = InkSoft,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "更新日志",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = Ink,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                null,
                                tint = InkFaint,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Divider()
                    SettingsRow(
                        icon = Icons.Rounded.Info,
                        title = "关于轻账",
                        value = "v${viewModel.appVersion}",
                        onClick = { showAbout = true }
                    )
                }
                Spacer(Modifier.height(24.dp))
                Text(
                    text = AppInfo.author,
                    fontSize = 11.sp,
                    color = InkFaint,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = AppInfo.EMAIL,
                    fontSize = 11.sp,
                    color = AmberDeep,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { sendFeedbackEmail(context) },
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "账本数据仅保存在这台设备上",
                    fontSize = 11.sp,
                    color = InkFaint,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
            }
        }
    }

    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            containerColor = Card,
            shape = RoundedCornerShape(24.dp),
            title = { Text("关于轻账", style = MaterialTheme.typography.titleLarge, color = Ink) },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Box(
                        Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_brand),
                            contentDescription = null,
                            modifier = Modifier
                                .size(76.dp)
                                .clip(CircleShape),
                            contentScale = ContentScale.Crop
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.app_name) + " v${viewModel.appVersion}" +
                            (currentChangelog?.let { " · ${it.date}" } ?: ""),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Ink
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "作者：${AppInfo.author}",
                        fontSize = 12.sp,
                        color = InkSoft,
                        lineHeight = 19.sp
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "反馈邮箱：${AppInfo.EMAIL}",
                        fontSize = 12.sp,
                        color = InkSoft
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "开源协议：${AppInfo.LICENSE}",
                        fontSize = 12.sp,
                        color = InkSoft
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "账本和流水只保存在本机，联网仅用于检查更新，不会上传记账数据。\n\n账单导入支持支付宝、微信官方账单，以及钱迹等应用导出的 CSV / JSON；通知自动记账只读取微信支付和支付宝的付款通知，不读取聊天内容。",
                        fontSize = 12.sp,
                        color = InkSoft,
                        lineHeight = 19.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { sendFeedbackEmail(context) }) {
                    Text("邮件反馈", color = AmberDeep, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAbout = false }) {
                    Text("关闭", color = InkSoft)
                }
            }
        )
    }

    if (showTheme) {
        AlertDialog(
            onDismissRequest = { showTheme = false },
            containerColor = Card,
            shape = RoundedCornerShape(24.dp),
            title = { Text("主题", style = MaterialTheme.typography.titleLarge, color = Ink) },
            text = {
                Column {
                    ThemeMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    viewModel.setThemeMode(mode)
                                    showTheme = false
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = mode == themeMode,
                                onClick = {
                                    viewModel.setThemeMode(mode)
                                    showTheme = false
                                }
                            )
                            Text(
                                text = mode.label,
                                fontSize = 14.sp,
                                color = Ink,
                                modifier = Modifier.padding(start = 4.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTheme = false }) {
                    Text("关闭", color = InkSoft)
                }
            }
        )
    }
}

@Composable
private fun Divider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 60.dp)
            .height(1.dp)
            .background(Line)
    )
}

private fun sendFeedbackEmail(context: Context) {
    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${AppInfo.EMAIL}")).apply {
        putExtra(Intent.EXTRA_SUBJECT, "轻账反馈")
    }
    runCatching { context.startActivity(intent) }
}

private fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    runCatching { context.startActivity(intent) }
        .onFailure {
            runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
}

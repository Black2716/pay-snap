/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-10-31
 * 协议: Apache License 2.0
 *
 * 文件: PaysnapRoot.kt
 * 说明: 主题分发、页面导航与首次引导
 */

package com.black2716.paysnap.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.black2716.paysnap.ui.assets.AssetsScreen
import com.black2716.paysnap.ui.books.BooksScreen
import com.black2716.paysnap.ui.categories.CategoriesScreen
import com.black2716.paysnap.ui.charts.ChartsScreen
import com.black2716.paysnap.ui.changelog.ChangelogScreen
import com.black2716.paysnap.ui.components.QianBottomBar
import com.black2716.paysnap.ui.diagnostics.DiagnosticsScreen
import com.black2716.paysnap.ui.home.HomeScreen
import com.black2716.paysnap.ui.importer.ImportScreen
import com.black2716.paysnap.ui.inbox.InboxScreen
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.black2716.paysnap.PaysnapApp
import com.black2716.paysnap.ui.life.LifeCreateScreen
import com.black2716.paysnap.ui.life.LifeDetailScreen
import com.black2716.paysnap.ui.life.LifeScreen
import com.black2716.paysnap.ui.life.LifeViewModel
import com.black2716.paysnap.ui.onboarding.OnboardingScreen
import com.black2716.paysnap.ui.profile.ProfileScreen
import com.black2716.paysnap.ui.record.RecordScreen
import com.black2716.paysnap.ui.theme.Paper
import com.black2716.paysnap.ui.theme.PaysnapTheme
import com.black2716.paysnap.ui.theme.ThemeMode
import com.black2716.paysnap.ui.update.UpdateDialog

/**
 * @param overlayEditTxnId 由悬浮窗「改一下」带进来的流水 id；非空时自动跳到记账页。
 * @param onOverlayEditConsumed 导航完成后回调，避免重组时重复跳转。
 */
@Composable
fun PaysnapRoot(
    viewModel: AppViewModel = viewModel(),
    overlayEditTxnId: Long? = null,
    onOverlayEditConsumed: () -> Unit = {}
) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    PaysnapTheme(darkTheme = darkTheme) {
        ApplySystemBars(darkTheme)
        val showGuide by viewModel.showGuide.collectAsStateWithLifecycle()
        val updateState by viewModel.updateState.collectAsStateWithLifecycle()

        Box(Modifier.fillMaxSize()) {
            PaysnapMain(
                viewModel = viewModel,
                overlayEditTxnId = overlayEditTxnId,
                onOverlayEditConsumed = onOverlayEditConsumed
            )
            if (showGuide) {
                OnboardingScreen(onFinish = viewModel::dismissGuide)
            } else {
                UpdateDialog(
                    state = updateState,
                    appVersion = viewModel.appVersion,
                    onDownload = viewModel::downloadUpdate,
                    onCancelDownload = viewModel::cancelDownload,
                    onInstall = viewModel::installUpdate,
                    onDismiss = viewModel::dismissUpdate
                )
            }
        }
    }
}

@Composable
private fun ApplySystemBars(darkTheme: Boolean) {
    val view = LocalView.current
    val activity = LocalContext.current.findActivity()
    SideEffect {
        if (activity != null) {
            val controller = WindowCompat.getInsetsController(activity.window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun PaysnapMain(
    viewModel: AppViewModel,
    overlayEditTxnId: Long?,
    onOverlayEditConsumed: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route ?: NavRoutes.HOME
    val rootRoutes = NavRoutes.ROOT

    // 悬浮窗「改一下」的导航必须等到 NavHost 的 graph 就绪。
    // 直接在首次组合里 navigate 会静默失败（graph 尚未 set），
    // 而那时调用 onOverlayEditConsumed 又会把 id 清掉，导致再也跳不过去。
    // 这里用 backStackEntry 出现作为「graph 已就绪」的信号。
    LaunchedEffect(overlayEditTxnId, backStackEntry) {
        val id = overlayEditTxnId ?: return@LaunchedEffect
        if (backStackEntry == null) return@LaunchedEffect
        // 用 try 而不是裸调用：navigate 在 graph 未就绪时抛的是
        // IllegalArgumentException，静默吞掉会让「点了没反应」无从排查。
        runCatching {
            navController.navigate(NavRoutes.record(id)) {
                launchSingleTop = true
            }
            android.util.Log.i("PaysnapNav", "navigated to record id=$id")
        }.onFailure { error ->
            android.util.Log.e("PaysnapNav", "navigate failed id=$id", error)
            // 导航失败也不能静默：至少回到首页让用户能自己找那条记录
            runCatching { navController.navigate(NavRoutes.HOME) }
        }
        onOverlayEditConsumed()
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val message by viewModel.message.collectAsStateWithLifecycle()
    LaunchedEffect(message) {
        val text = message
        if (text != null) {
            snackbarHostState.showSnackbar(text)
            viewModel.clearMessage()
        }
    }

    Scaffold(
        containerColor = Paper,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = RoundedCornerShape(14.dp)
                )
            }
        },
        bottomBar = {
            if (route in rootRoutes) {
                QianBottomBar(
                    selectedRoute = route,
                    onSelect = { target ->
                        if (target != route) {
                            navController.navigate(target) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                    onAdd = { navController.navigate(NavRoutes.record(null)) }
                )
            }
        }
    ) { padding ->
        Box(
            Modifier
                .padding(padding)
                .statusBarsPadding()
        ) {
            // 生活模块的三个页面都要从 AppContainer 取 lifeDao。
            // 在 NavHost 外取一次，避免每个 composable 里各写一遍 LocalContext.current。
            val lifeContext = LocalContext.current

            NavHost(
                navController = navController,
                startDestination = NavRoutes.HOME,
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (route in rootRoutes) Modifier
                        else Modifier.navigationBarsPadding()
                    )
            ) {
                composable(NavRoutes.HOME) {
                    HomeScreen(
                        viewModel = viewModel,
                        onEditTxn = { navController.navigate(NavRoutes.record(it)) },
                        onOpenInbox = { navController.navigate(NavRoutes.INBOX) },
                        onManageBooks = { navController.navigate(NavRoutes.BOOKS) },
                        onOpenCharts = { navController.navigate(NavRoutes.CHARTS) },
                        onOpenAssets = { navController.navigate(NavRoutes.ASSETS) },
                        onOpenSearch = { navController.navigate(NavRoutes.SEARCH) }
                    )
                }
                composable(NavRoutes.SEARCH) {
                    com.black2716.paysnap.ui.search.SearchScreen(
                        viewModel = viewModel,
                        onEditTxn = { navController.navigate(NavRoutes.record(it)) },
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(NavRoutes.RECYCLE) {
                    com.black2716.paysnap.ui.recycle.RecycledScreen(
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() }
                    )
                }
                // 生活模块：列表 → 详情 / 新建。
                // 详情只传 id，页面自己查库装配（与账目的 record?txnId= 保持一致）。
                composable(NavRoutes.LIFE) {
                    val lifeVm: LifeViewModel = viewModel(
                        factory = viewModelFactory {
                            initializer {
                                LifeViewModel((lifeContext.applicationContext as PaysnapApp).container.lifeDao)
                            }
                        }
                    )
                    LifeScreen(
                        viewModel = lifeVm,
                        onOpenRecord = { navController.navigate(NavRoutes.lifeDetail(it)) },
                        onCreate = { navController.navigate(NavRoutes.lifeCreate(it)) },
                        onOpenCalendar = { navController.navigate(NavRoutes.LIFE_CALENDAR) },
                        onOpenStats = { navController.navigate(NavRoutes.LIFE_STATS) },
                        onOpenTemplates = { navController.navigate(NavRoutes.LIFE_TEMPLATES) }
                    )
                }
                composable(NavRoutes.LIFE_CALENDAR) {
                    val lifeVm: LifeViewModel = viewModel(
                        factory = viewModelFactory {
                            initializer {
                                LifeViewModel((lifeContext.applicationContext as PaysnapApp).container.lifeDao)
                            }
                        }
                    )
                    com.black2716.paysnap.ui.life.LifeCalendarScreen(
                        viewModel = lifeVm,
                        onOpenRecord = { navController.navigate(NavRoutes.lifeDetail(it)) },
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(NavRoutes.LIFE_TEMPLATES) {
                    val lifeVm: LifeViewModel = viewModel(
                        factory = viewModelFactory {
                            initializer {
                                LifeViewModel((lifeContext.applicationContext as PaysnapApp).container.lifeDao)
                            }
                        }
                    )
                    com.black2716.paysnap.ui.life.LifeTemplateManageScreen(
                        viewModel = lifeVm,
                        onEditFields = { navController.navigate(NavRoutes.lifeTemplateEdit(it)) },
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(
                    NavRoutes.LIFE_TEMPLATE_EDIT,
                    arguments = listOf(navArgument(NavRoutes.ARG_EDIT_TEMPLATE_ID) {
                        type = NavType.LongType; defaultValue = 0L
                    })
                ) { entry ->
                    val lifeVm: LifeViewModel = viewModel(
                        factory = viewModelFactory {
                            initializer {
                                LifeViewModel((lifeContext.applicationContext as PaysnapApp).container.lifeDao)
                            }
                        }
                    )
                    com.black2716.paysnap.ui.life.LifeTemplateEditScreen(
                        viewModel = lifeVm,
                        templateId = entry.arguments?.getLong(NavRoutes.ARG_EDIT_TEMPLATE_ID) ?: 0L,
                        onDone = { navController.popBackStack() }
                    )
                }
                composable(NavRoutes.LIFE_STATS) {
                    val lifeVm: LifeViewModel = viewModel(
                        factory = viewModelFactory {
                            initializer {
                                LifeViewModel((lifeContext.applicationContext as PaysnapApp).container.lifeDao)
                            }
                        }
                    )
                    com.black2716.paysnap.ui.life.LifeStatsScreen(
                        viewModel = lifeVm,
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(
                    NavRoutes.LIFE_EDIT,
                    arguments = listOf(navArgument(NavRoutes.ARG_LIFE_EDIT_ID) {
                        type = NavType.LongType; defaultValue = 0L
                    })
                ) { entry ->
                    val lifeVm: LifeViewModel = viewModel(
                        factory = viewModelFactory {
                            initializer {
                                LifeViewModel((lifeContext.applicationContext as PaysnapApp).container.lifeDao)
                            }
                        }
                    )
                    com.black2716.paysnap.ui.life.LifeEditScreen(
                        viewModel = lifeVm,
                        recordId = entry.arguments?.getLong(NavRoutes.ARG_LIFE_EDIT_ID) ?: 0L,
                        onDone = { navController.popBackStack() }
                    )
                }
                composable(NavRoutes.LIFE_REVIEW) {
                    val lifeVm: LifeViewModel = viewModel(
                        factory = viewModelFactory {
                            initializer {
                                LifeViewModel((lifeContext.applicationContext as PaysnapApp).container.lifeDao)
                            }
                        }
                    )
                    com.black2716.paysnap.ui.life.LifeReviewScreen(
                        viewModel = lifeVm,
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(
                    NavRoutes.LIFE_DETAIL,
                    arguments = listOf(navArgument(NavRoutes.ARG_LIFE_RECORD_ID) {
                        type = NavType.LongType; defaultValue = 0L
                    })
                ) { entry ->
                    val lifeVm: LifeViewModel = viewModel(
                        factory = viewModelFactory {
                            initializer {
                                LifeViewModel((lifeContext.applicationContext as PaysnapApp).container.lifeDao)
                            }
                        }
                    )
                    LifeDetailScreen(
                        viewModel = lifeVm,
                        recordId = entry.arguments?.getLong(NavRoutes.ARG_LIFE_RECORD_ID) ?: 0L,
                        onBack = { navController.popBackStack() },
                        onEdit = {
                            navController.navigate(
                                NavRoutes.lifeEdit(entry.arguments?.getLong(NavRoutes.ARG_LIFE_RECORD_ID) ?: 0L)
                            )
                        }
                    )
                }
                composable(
                    NavRoutes.LIFE_CREATE,
                    arguments = listOf(navArgument(NavRoutes.ARG_LIFE_TEMPLATE_ID) {
                        type = NavType.LongType; defaultValue = 0L
                    })
                ) { entry ->
                    val lifeVm: LifeViewModel = viewModel(
                        factory = viewModelFactory {
                            initializer {
                                LifeViewModel((lifeContext.applicationContext as PaysnapApp).container.lifeDao)
                            }
                        }
                    )
                    LifeCreateScreen(
                        viewModel = lifeVm,
                        templateId = entry.arguments?.getLong(NavRoutes.ARG_LIFE_TEMPLATE_ID) ?: 0L,
                        onDone = { navController.popBackStack() }
                    )
                }
                composable(NavRoutes.CHARTS) { ChartsScreen(viewModel) }
                composable(NavRoutes.ASSETS) { AssetsScreen(viewModel) }
                composable(NavRoutes.PROFILE) {
                    ProfileScreen(
                        viewModel = viewModel,
                        onOpenBooks = { navController.navigate(NavRoutes.BOOKS) },
                        onOpenCategories = { navController.navigate(NavRoutes.CATEGORIES) },
                        onOpenImport = { navController.navigate(NavRoutes.IMPORT) },
                        onOpenInbox = { navController.navigate(NavRoutes.INBOX) },
                        onOpenChangelog = { navController.navigate(NavRoutes.CHANGELOG) },
                        onOpenDiagnostics = { navController.navigate(NavRoutes.DIAGNOSTICS) },
                        onOpenRecycle = { navController.navigate(NavRoutes.RECYCLE) },
                        onOpenSearch = { navController.navigate(NavRoutes.SEARCH) }
                    )
                }
                composable(NavRoutes.DIAGNOSTICS) {
                    DiagnosticsScreen(onBack = { navController.popBackStack() })
                }
                composable(NavRoutes.CHANGELOG) {
                    ChangelogScreen(
                        currentVersion = viewModel.appVersion,
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(
                    route = NavRoutes.RECORD,
                    arguments = listOf(
                        navArgument(NavRoutes.ARG_TXN_ID) {
                            type = NavType.LongType
                            defaultValue = NavRoutes.NEW_TXN_ID
                        }
                    )
                ) { entry ->
                    val id = entry.arguments?.getLong(NavRoutes.ARG_TXN_ID)?.takeIf { it > 0 }
                    RecordScreen(
                        viewModel = viewModel,
                        editId = id,
                        onClose = { navController.popBackStack() }
                    )
                }
                composable(NavRoutes.BOOKS) {
                    BooksScreen(viewModel) { navController.popBackStack() }
                }
                composable(NavRoutes.CATEGORIES) {
                    CategoriesScreen(viewModel) { navController.popBackStack() }
                }
                composable(NavRoutes.IMPORT) {
                    ImportScreen(viewModel) { navController.popBackStack() }
                }
                composable(NavRoutes.INBOX) {
                    InboxScreen(
                        viewModel = viewModel,
                        onEdit = { navController.navigate(NavRoutes.record(it)) },
                        onBack = { navController.popBackStack() }
                    )
                }
            }
        }
    }
}

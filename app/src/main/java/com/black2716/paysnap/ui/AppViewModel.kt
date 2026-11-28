/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-10-31
 * 协议: Apache License 2.0
 *
 * 文件: AppViewModel.kt
 * 说明: 界面状态与业务操作
 */

package com.black2716.paysnap.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.black2716.paysnap.PaysnapApp
import com.black2716.paysnap.data.Account
import com.black2716.paysnap.data.AccountType
import com.black2716.paysnap.data.Book
import com.black2716.paysnap.data.Category
import com.black2716.paysnap.data.SettingsStore
import com.black2716.paysnap.data.Txn
import com.black2716.paysnap.data.TxnKind
import com.black2716.paysnap.data.TxnStatus
import com.black2716.paysnap.export.TxnCsv
import com.black2716.paysnap.export.TxnExporter
import com.black2716.paysnap.importer.BillImporter
import com.black2716.paysnap.overlay.OverlayPermissionHelper
import com.black2716.paysnap.importer.BillRow
import com.black2716.paysnap.importer.ImportCommit
import com.black2716.paysnap.importer.ParsedBill
import com.black2716.paysnap.ui.theme.ThemeMode
import com.black2716.paysnap.update.InstallResult
import com.black2716.paysnap.update.UpdateCheckResult
import com.black2716.paysnap.update.UpdateChecker
import com.black2716.paysnap.update.UpdateInstaller
import com.black2716.paysnap.update.UpdateUiState
import com.black2716.paysnap.util.Dates
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter

data class AccountUi(val account: Account, val balance: Long)

data class TxnUi(
    val txn: Txn,
    val category: Category?,
    val account: Account?,
    val toAccount: Account?
)

data class MonthSummary(val expense: Long, val income: Long) {
    val balance: Long get() = income - expense
}

data class CategorySlice(
    val category: Category?,
    val amount: Long,
    val fraction: Float,
    val colorIndex: Int
)

data class ChartData(
    val expenseTotal: Long,
    val incomeTotal: Long,
    val expense: List<CategorySlice>,
    val income: List<CategorySlice>
)

data class MonthBar(val label: String, val expense: Long, val income: Long)

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = (application as PaysnapApp).container.repository
    private val settings = SettingsStore(application)

    val appVersion: String = runCatching {
        application.packageManager.getPackageInfo(application.packageName, 0).versionName
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: "1.0.0"

    private val _themeMode = MutableStateFlow(settings.themeMode)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _showGuide = MutableStateFlow(!settings.guideDone)
    val showGuide: StateFlow<Boolean> = _showGuide.asStateFlow()

    private val _updateState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val updateState: StateFlow<UpdateUiState> = _updateState.asStateFlow()

    private var checkJob: Job? = null
    private var downloadJob: Job? = null
    private var downloadToken = 0

    val books: StateFlow<List<Book>> = repo.observeBooks().stateInUi(viewModelScope, emptyList())

    val categories: StateFlow<List<Category>> =
        repo.observeCategories().stateInUi(viewModelScope, emptyList())

    private val accounts: StateFlow<List<Account>> =
        repo.observeAccounts().stateInUi(viewModelScope, emptyList())

    private val accountDeltas =
        repo.observeAccountDeltas().stateInUi(viewModelScope, emptyList())

    val accountsUi: StateFlow<List<AccountUi>> = combine(accounts, accountDeltas) { list, deltas ->
        val deltaMap = deltas.associate { it.accountId to it.delta }
        list.map { AccountUi(it, it.initialBalance + (deltaMap[it.id] ?: 0L)) }
    }.stateInUi(viewModelScope, emptyList())

    private val storedBookId = MutableStateFlow(settings.bookId)
    val currentBookId: StateFlow<Long> = storedBookId.asStateFlow()

    private val validBookId: StateFlow<Long> = combine(books, storedBookId) { list, id ->
        when {
            list.isEmpty() -> 0L
            list.any { it.id == id } -> id
            else -> list.first().id
        }
    }.stateInUi(viewModelScope, 0L)

    val currentBook: StateFlow<Book?> = combine(books, validBookId) { list, id ->
        list.firstOrNull { it.id == id } ?: list.firstOrNull()
    }.stateInUi(viewModelScope, null)

    val month = MutableStateFlow(YearMonth.now())

    val canGoNextMonth: StateFlow<Boolean> = month
        .map { it < YearMonth.now() }
        .stateInUi(viewModelScope, false)

    private val rawTxns: StateFlow<List<Txn>> =
        combine(validBookId, month) { id, m -> id to m }
            .flatMapLatest { (id, m) ->
                if (id <= 0) flowOf(emptyList()) else repo.observeMonth(
                    id,
                    Dates.monthStart(m),
                    Dates.monthEndExclusive(m)
                )
            }
            .stateInUi(viewModelScope, emptyList())

    val txns: StateFlow<List<TxnUi>> =
        combine(rawTxns, categories, accountsUi) { list, cats, accs ->
            list.toTxnUi(cats, accs)
        }.stateInUi(viewModelScope, emptyList())

    val summary: StateFlow<MonthSummary> = txns
        .map { list -> MonthSummary(expense = list.sumAmountOf(TxnKind.EXPENSE), income = list.sumAmountOf(TxnKind.INCOME)) }
        .stateInUi(viewModelScope, MonthSummary(0, 0))

    val pending: StateFlow<List<TxnUi>> =
        combine(repo.observePending(), categories, accountsUi) { list, cats, accs ->
            list.toTxnUi(cats, accs)
        }.stateInUi(viewModelScope, emptyList())

    val pendingCount: StateFlow<Int> = pending
        .map { it.size }
        .stateInUi(viewModelScope, 0)

    val chartData: StateFlow<ChartData> = txns
        .map { ChartBuilder.buildChart(it) }
        .stateInUi(viewModelScope, ChartData(0, 0, emptyList(), emptyList()))

    val sixMonths: StateFlow<List<MonthBar>> =
        combine(validBookId, month) { id, m -> id to m }
            .flatMapLatest { (id, m) ->
                if (id <= 0) {
                    flowOf(emptyList())
                } else {
                    repo.observeMonth(
                        id,
                        Dates.monthStart(m.minusMonths(5)),
                        Dates.monthEndExclusive(m)
                    ).map { list -> ChartBuilder.buildMonths(list, m) }
                }
            }
            .stateInUi(viewModelScope, emptyList())

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
        viewModelScope.launch {
            repo.seedIfNeeded()
            val saved = settings.bookId
            val first = repo.firstBookId() ?: 0L
            if (saved <= 0) selectBook(first)
        }
        viewModelScope.launch {
            delay(1_500)
            performUpdateCheck(manual = false)
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    /**
     * 供界面直接提示一句话（走既有的 Snackbar 通道）。
     *
     * 用于「用户点了某个操作、结果没成功」这类需要立刻反馈的场景 ——
     * 否则用户只能看到「点了没反应」，无法判断是没生效还是崩了。
     */
    fun showMessage(text: String) {
        _message.value = text
    }

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        settings.themeMode = mode
    }

    fun openGuide() {
        _showGuide.value = true
    }

    fun dismissGuide() {
        settings.guideDone = true
        _showGuide.value = false
    }

    fun checkForUpdates(manual: Boolean) {
        if (checkJob?.isActive == true) return
        if (_updateState.value is UpdateUiState.Downloading) return
        if (manual) _updateState.value = UpdateUiState.Checking
        checkJob = viewModelScope.launch {
            performUpdateCheck(manual)
        }
    }

    private suspend fun performUpdateCheck(manual: Boolean) {
        when (val result = UpdateChecker.check(getApplication())) {
            is UpdateCheckResult.Available -> {
                _updateState.value = UpdateUiState.Available(result.info)
            }

            is UpdateCheckResult.UpToDate -> {
                if (_updateState.value is UpdateUiState.Checking) {
                    _updateState.value = UpdateUiState.Idle
                }
                if (manual) _message.value = "已经是最新版本"
            }

            is UpdateCheckResult.Failed -> {
                if (_updateState.value is UpdateUiState.Checking) {
                    _updateState.value = UpdateUiState.Idle
                }
                if (manual) _message.value = "检查更新失败：${result.message}"
            }
        }
    }

    fun downloadUpdate() {
        val info = when (val state = _updateState.value) {
            is UpdateUiState.Available -> state.info
            is UpdateUiState.Error -> state.info
            else -> return
        }
        downloadJob?.cancel()
        val token = ++downloadToken
        _updateState.value = UpdateUiState.Downloading(info, -1)
        downloadJob = viewModelScope.launch {
            try {
                val file = UpdateInstaller.download(getApplication(), info) { progress ->
                    if (token == downloadToken) {
                        _updateState.value = UpdateUiState.Downloading(info, progress)
                    }
                }
                if (token == downloadToken) {
                    _updateState.value = UpdateUiState.Ready(info, file)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (token == downloadToken) {
                    _updateState.value = UpdateUiState.Error(
                        info,
                        "下载失败，请检查网络后重试"
                    )
                }
            }
        }
    }

    fun cancelDownload() {
        downloadToken++
        downloadJob?.cancel()
        downloadJob = null
        _updateState.value = UpdateUiState.Idle
    }

    fun dismissUpdate() {
        if (_updateState.value is UpdateUiState.Downloading) return
        _updateState.value = UpdateUiState.Idle
    }

    fun installUpdate() {
        val ready = _updateState.value as? UpdateUiState.Ready ?: return
        when (UpdateInstaller.install(getApplication(), ready.file)) {
            InstallResult.STARTED -> _updateState.value = UpdateUiState.Idle
            InstallResult.NEED_PERMISSION ->
                _message.value = "请在系统设置中允许轻账安装应用后重试"

            InstallResult.FAILED ->
                _message.value = "无法打开系统安装程序"
        }
    }

    fun selectBook(id: Long) {
        storedBookId.value = id
        settings.bookId = id
    }

    fun previousMonth() {
        month.value = month.value.minusMonths(1)
    }

    fun nextMonth() {
        if (month.value < YearMonth.now()) month.value = month.value.plusMonths(1)
    }

    fun goToCurrentMonth() {
        month.value = YearMonth.now()
    }

    fun saveTxn(
        editId: Long?,
        kind: TxnKind,
        amount: Long,
        accountId: Long,
        toAccountId: Long?,
        categoryId: Long?,
        time: Long,
        note: String,
        counterparty: String = ""
    ) {
        if (amount <= 0 || accountId <= 0) return
        viewModelScope.launch {
            val cleanTo = if (kind == TxnKind.TRANSFER) toAccountId else null
            val cleanCategory = if (kind == TxnKind.TRANSFER) null else categoryId
            if (editId != null) {
                val old = repo.txnById(editId) ?: return@launch
                repo.updateTxn(
                    old.copy(
                        accountId = accountId,
                        toAccountId = cleanTo,
                        categoryId = cleanCategory,
                        kind = kind,
                        amount = amount,
                        time = time,
                        note = note,
                        counterparty = counterparty,
                        status = TxnStatus.CONFIRMED
                    )
                )
            } else {
                val bookId = validBookId.value
                if (bookId <= 0) return@launch
                repo.insertTxn(
                    Txn(
                        bookId = bookId,
                        accountId = accountId,
                        toAccountId = cleanTo,
                        categoryId = cleanCategory,
                        kind = kind,
                        amount = amount,
                        time = time,
                        note = note,
                        counterparty = counterparty,
                        status = TxnStatus.CONFIRMED
                    )
                )
            }
        }
    }

    // ---- 回收站 ----

    /** 回收站列表。与首页同一个 TxnUi，所以卡片样式、金额符号都不用再写一遍。 */
    val recycled: StateFlow<List<TxnUi>> =
        combine(repo.observeRecycled(), categories, accountsUi) { list, cats, accs ->
            list.toTxnUi(cats, accs)
        }.stateInUi(viewModelScope, emptyList())

    val recycledCount: StateFlow<Int> = recycled
        .map { it.size }
        .stateInUi(viewModelScope, 0)

    fun restoreTxn(id: Long) {
        viewModelScope.launch {
            repo.restoreTxn(id)
            _message.value = "已恢复到账本"
        }
    }

    fun purgeTxn(id: Long) {
        viewModelScope.launch { repo.purgeTxn(id) }
    }

    fun purgeAllRecycled() {
        viewModelScope.launch {
            repo.purgeAllRecycled()
            _message.value = "回收站已清空"
        }
    }

    // ---- 搜索 ----

    /** 当前搜索条件。界面直接改它，结果流会自动重查。 */
    val searchQuery = MutableStateFlow(SearchQuery())

    val searchResults: StateFlow<List<TxnUi>> =
        combine(validBookId, searchQuery) { id, q -> id to q }
            .flatMapLatest { (id, q) ->
                if (id <= 0) {
                    flowOf(emptyList())
                } else {
                    val (start, end) = q.range.bounds()
                    repo.search(id, q.keyword, q.kind, start, end, q.accountId, q.categoryId)
                }
            }
            // 三路合并要用顶层的 combine(f1, f2, f3)：Flow 的链式 .combine 只有「接收者 + 一个流」这一种重载。
            .let { raw -> combine(raw, categories, accountsUi) { list, cats, accs -> list.toTxnUi(cats, accs) } }
            .stateInUi(viewModelScope, emptyList())

    fun setSearchKeyword(text: String) {
        searchQuery.value = searchQuery.value.copy(keyword = text)
    }

    fun setSearchKind(kind: TxnKind?) {
        searchQuery.value = searchQuery.value.copy(kind = kind)
    }

    fun setSearchRange(range: SearchRange) {
        searchQuery.value = searchQuery.value.copy(range = range)
    }

    fun setSearchAccount(accountId: Long?) {
        searchQuery.value = searchQuery.value.copy(accountId = accountId)
    }

    fun setSearchCategory(categoryId: Long?) {
        searchQuery.value = searchQuery.value.copy(categoryId = categoryId)
    }

    fun resetSearch() {
        searchQuery.value = SearchQuery(range = searchQuery.value.range)
    }

    /**
     * 按当前条件导出 CSV。
     *
     * 一次查询而不是流式收集：导出范围由用户选的档位决定（最多「全部」），
     * 一本账几年的流水也就几千行，一次性取完再拼字符串比边收集边写简单得多，
     * 也不会出现「导到一半用户退出了导出成半截文件」。
     *
     * @param onResult 成功给出文件，失败给 null 并已提示过原因。
     */
    fun exportCsv(context: Context, query: SearchQuery, onResult: (File?) -> Unit) {
        viewModelScope.launch {
            val bookId = validBookId.value
            if (bookId <= 0) {
                _message.value = "还没有账本，先建一个"
                onResult(null)
                return@launch
            }
            val (start, end) = query.range.bounds()
            val result = runCatching {
                val rows = repo.search(
                    bookId = bookId,
                    keyword = query.keyword,
                    kind = query.kind,
                    start = start,
                    end = end,
                    accountId = query.accountId,
                    categoryId = query.categoryId
                ).first()
                val catNames = categories.value.associate { it.id to it.name }
                val accNames = accountsUi.value.associate { it.account.id to it.account.name }
                val text = TxnCsv.build(rows, { catNames[it] }, { accNames[it] })
                val stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm")
                    .format(LocalDateTime.now())
                val name = "轻账-${query.range.label}-$stamp.csv"
                withContext(Dispatchers.IO) { TxnExporter.write(context, name, text) }
            }
            result.onSuccess { file ->
                _message.value = "已导出 ${file.name}"
                onResult(file)
            }.onFailure { error ->
                // 这里的失败必须让用户看见：导出没成功却毫无提示，
                // 用户只会反复点，最后以为功能坏了。
                _message.value = "导出失败：${error.message ?: "写文件出错"}"
                onResult(null)
            }
        }
    }

    fun deleteTxn(id: Long) {
        viewModelScope.launch { repo.deleteTxn(id) }
    }

    suspend fun getTxn(id: Long): Txn? = repo.txnById(id)

    fun addBook(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = repo.addBook(name)
            if (id > 0) selectBook(id)
        }
    }

    fun renameBook(book: Book, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { repo.renameBook(book, name) }
    }

    fun deleteBook(id: Long) {
        viewModelScope.launch {
            if (!repo.deleteBook(id)) _message.value = "至少要保留一个账本"
        }
    }

    fun addAccount(
        name: String,
        type: AccountType,
        initialBalance: Long,
        onDone: () -> Unit
    ) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repo.addAccount(name, type, initialBalance)
            onDone()
        }
    }

    fun updateAccount(account: Account, name: String, initialBalance: Long) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repo.updateAccount(account.copy(name = name.trim(), initialBalance = initialBalance))
        }
    }

    fun deleteAccount(id: Long) {
        viewModelScope.launch {
            if (!repo.deleteAccount(id)) _message.value = "这个账户下还有流水，不能删除"
        }
    }

    fun addCategory(name: String, kind: TxnKind, iconKey: String, colorIndex: Int) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val exists = categories.value.any { it.name == name.trim() && it.kind == kind }
            if (exists) {
                _message.value = "已经有同名分类了"
                return@launch
            }
            repo.addCategory(name, kind, iconKey, colorIndex)
        }
    }

    fun deleteCategory(id: Long) {
        viewModelScope.launch {
            if (!repo.deleteCategory(id)) _message.value = "这个分类下还有流水，不能删除"
        }
    }

    fun createPendingToConfirmed(txnId: Long) {
        viewModelScope.launch { repo.confirmPending(txnId) }
    }

    fun discardPending(txnId: Long) {
        viewModelScope.launch { repo.discardPending(txnId) }
    }

    suspend fun parseBill(context: Context, uri: Uri, password: String): ParsedBill =
        BillImporter.load(context, uri, password)

    fun commitImport(rows: List<BillRow>, accountId: Long, onResult: (ImportCommit) -> Unit) {
        viewModelScope.launch {
            val bookId = validBookId.value
            if (bookId <= 0 || accountId <= 0) return@launch
            val commit = repo.commitImport(bookId, accountId, rows)
            if (commit.imported > 0) {
                rows.maxOfOrNull { it.time }?.let { latest ->
                    month.value = YearMonth.from(Dates.toLocalDate(latest))
                }
            }
            onResult(commit)
        }
    }

    fun isNotificationAccessEnabled(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    /**
     * 短信权限是否已授予。
     *
     * 短信自动记账需要 RECEIVE_SMS（危险权限），必须引导用户手动授予；
     * 未授予时通道静默不工作，不会崩，所以这里只用于在设置页显示状态。
     */
    /**
     * 通知权限是否已授予。
     *
     * 悬浮窗跑在前台服务里，前台服务必须有通知；Android 13+ 没有
     * POST_NOTIFICATIONS 时 startForeground 直接抛异常 ——
     * 用户看到的就是「开了悬浮窗权限却从来不见弹」。
     */
    fun areNotificationsEnabled(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun isSmsAccessEnabled(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) ==
            PackageManager.PERMISSION_GRANTED

    /** 悬浮窗开关的当前值。 */
    fun isPopupEnabled(): Boolean = settings.popupEnabled

    /**
     * 切换悬浮窗开关。
     *
     * 打开前必须已有悬浮窗权限，否则设成 true 也不会真的弹（[com.black2716.paysnap.PaysnapApp.AppContainer.maybeShowPopup]
     * 会拦住），用户会以为坏了。所以这里在没权限时返回 false，由界面去申请权限。
     */
    fun setPopupEnabled(context: Context, enabled: Boolean): Boolean {
        if (enabled && !OverlayPermissionHelper.canDrawOverlays(context)) return false
        settings.popupEnabled = enabled
        return true
    }

    /** 生活提醒开关的当前值。 */
    fun isLifeReminderEnabled(): Boolean = settings.lifeReminderEnabled

    /**
     * 切换生活提醒。
     *
     * 打开时立刻排闹钟、关闭时立刻取消 —— 两者都必须在同一次调用里做，
     * 否则用户关掉开关后仍会收到一条「已经排好但没被取消」的通知，
     * 那种情况下他只会认为开关是坏的。
     */
    fun setLifeReminderEnabled(context: Context, enabled: Boolean) {
        settings.lifeReminderEnabled = enabled
        if (enabled) {
            com.black2716.paysnap.life.LifeReminderScheduler.schedule(context)
        } else {
            com.black2716.paysnap.life.LifeReminderScheduler.cancel(context)
        }
    }
}

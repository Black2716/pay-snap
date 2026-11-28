/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-10-31
 * 协议: Apache License 2.0
 *
 * 文件: AppRepository.kt
 * 说明: 数据仓库，统一读写与记账规则
 */

package com.black2716.paysnap.data

import androidx.room.withTransaction
import com.black2716.paysnap.importer.BillRow
import com.black2716.paysnap.importer.ImportCommit
import com.black2716.paysnap.ingest.IngestDecision
import com.black2716.paysnap.ingest.IngestDeduplicator
import com.black2716.paysnap.ingest.IncomingTxn
import com.black2716.paysnap.logic.CategoryRules
import com.black2716.paysnap.ui.theme.CATEGORY_COLOR_COUNT
import kotlinx.coroutines.flow.Flow

class AppRepository(private val db: AppDatabase) {

    private val bookDao = db.bookDao()
    private val accountDao = db.accountDao()
    private val categoryDao = db.categoryDao()
    private val txnDao = db.txnDao()

    fun observeBooks(): Flow<List<Book>> = bookDao.observeAll()
    fun observeAccounts(): Flow<List<Account>> = accountDao.observeAll()
    fun observeAccountDeltas(): Flow<List<AccountDelta>> = txnDao.observeAccountDeltas()
    fun observeCategories(): Flow<List<Category>> = categoryDao.observeAll()
    fun observeMonth(bookId: Long, start: Long, end: Long): Flow<List<Txn>> =
        txnDao.observeRange(bookId, start, end)

    fun observePending(): Flow<List<Txn>> = txnDao.observePending()

    suspend fun seedIfNeeded() {
        db.withTransaction {
            if (bookDao.count() > 0) {
                // 已有数据的老用户：只补缺失的预设账户。
                //
                // 为什么需要这一步：种子数据只在空库时完整写入一次。
                // 此后如果代码里新增了账户类型（例如云闪付），老库里就没有对应账户，
                // 自动记账收到该类型的消息时会因为「找不到账户」而丢弃记录 ——
                // 用户会以为功能坏了。这里按类型补一次，且不碰用户已有的账户。
                backfillMissingAccounts()
                return@withTransaction
            }

            bookDao.insert(Book(name = Seed.DEFAULT_BOOK_NAME))
            Seed.accounts.forEachIndexed { index, preset ->
                accountDao.insert(
                    Account(name = preset.name, type = preset.type, sortOrder = index)
                )
            }

            var expenseOrder = 0
            var incomeOrder = 0
            Seed.categories.forEach { preset ->
                val order = if (preset.kind == TxnKind.INCOME) incomeOrder++ else expenseOrder++
                categoryDao.insert(
                    Category(
                        name = preset.name,
                        iconKey = preset.iconKey,
                        colorIndex = preset.colorIndex,
                        kind = preset.kind,
                        sortOrder = order,
                        isPreset = true
                    )
                )
            }
        }
    }

    /**
     * 补齐缺失的预设账户（按 [Account.type] 判断是否已存在）。
     *
     * 只补不删、不改名：用户可能把「银行卡」改成「招行储蓄卡」，
     * 只要类型还在就不动它。新增账户的 sortOrder 接在现有最大序号之后。
     */
    private suspend fun backfillMissingAccounts() {
        val existing = accountDao.all()
        val existingTypes = existing.map { it.type }.toSet()
        var nextOrder = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1

        Seed.accounts.forEach { preset ->
            if (preset.type in existingTypes) return@forEach
            accountDao.insert(
                Account(
                    name = preset.name,
                    type = preset.type,
                    sortOrder = nextOrder++
                )
            )
        }
    }

    suspend fun firstBookId(): Long? = bookDao.all().firstOrNull()?.id

    suspend fun insertTxn(txn: Txn): Long = txnDao.insert(txn)

    suspend fun updateTxn(txn: Txn) = txnDao.update(txn)

    /**
     * 移入回收站（软删除）。
     *
     * 记账记录的删除绝大多数是手滑：要么点错行，要么想改却按了删。
     * 直接 DELETE 一次就永久丢账，对纯本地、没有云端副本的应用等于数据灾难，
     * 所以删除统一改成打时间戳，所有查询靠 deletedAt IS NULL 把它藏起来。
     */
    suspend fun deleteTxn(id: Long) = txnDao.softDelete(id, System.currentTimeMillis())

    suspend fun txnById(id: Long): Txn? = txnDao.byId(id)

    suspend fun addBook(name: String): Long =
        bookDao.insert(Book(name = name.trim()))

    suspend fun renameBook(book: Book, newName: String) =
        bookDao.update(book.copy(name = newName.trim()))

    suspend fun deleteBook(id: Long): Boolean = db.withTransaction {
        if (bookDao.count() <= 1) {
            false
        } else {
            txnDao.deleteByBook(id)
            bookDao.delete(id)
            true
        }
    }

    suspend fun addAccount(name: String, type: AccountType, initialBalance: Long): Long {
        val order = accountDao.all().size
        return accountDao.insert(
            Account(
                name = name.trim(),
                type = type,
                initialBalance = initialBalance,
                sortOrder = order
            )
        )
    }

    suspend fun updateAccount(account: Account) = accountDao.update(account)

    suspend fun deleteAccount(id: Long): Boolean {
        if (txnDao.countForAccount(id) > 0) return false
        accountDao.delete(id)
        return true
    }

    suspend fun addCategory(name: String, kind: TxnKind, iconKey: String, colorIndex: Int): Long {
        val order = categoryDao.all().count { it.kind == kind }
        return categoryDao.insert(
            Category(
                name = name.trim(),
                iconKey = iconKey,
                colorIndex = colorIndex,
                kind = kind,
                sortOrder = order
            )
        )
    }

    suspend fun deleteCategory(id: Long): Boolean {
        if (txnDao.countForCategory(id) > 0) return false
        categoryDao.delete(id)
        return true
    }

    suspend fun confirmPending(id: Long) {
        val txn = txnDao.byId(id) ?: return
        txnDao.update(txn.copy(status = TxnStatus.CONFIRMED))
    }

    /**
     * 收件箱里「不是我的账」也进回收站而不是直接抹掉。
     *
     * 误点的代价一样高：用户可能在忙碌中滑掉一条真实扣款，
     * 之后对不上账时至少还能从回收站捞回来。
     */
    suspend fun discardPending(id: Long) = txnDao.softDelete(id, System.currentTimeMillis())

    /**
     * 自动记账的统一入口：短信与支付通知都走这里。
     *
     * 与旧版 [captureNotification] 的区别：
     * - 旧版只按「2 分钟内同账户同金额」去重，两条通道同时触发会产生重复记录；
     * - 新版先按单号精确匹配，再按 5 分钟窗口匹配，并且不是简单丢弃：
     *   后到的消息可以用来补全先到记录缺失的对方名称或单号。
     *
     * 写入的流水一律为 [TxnStatus.PENDING]，需要用户在收件箱确认后才计入账目。
     *
     * @return 实际发生了什么，调用方（如悬浮窗）可据此决定是否提示用户。
     */
    suspend fun ingest(incoming: IncomingTxn): IngestOutcome = db.withTransaction {
        val book = bookDao.all().firstOrNull() ?: return@withTransaction IngestOutcome.NoBook
        val account = accountDao.firstByType(incoming.accountType.name)
            ?: return@withTransaction IngestOutcome.NoAccount(incoming.accountType)

        // 1. 幂等键精确匹配。
        //    有单号查 refNo 列；没有单号时用来源指纹查 externalId 列 ——
        //    后者专门用于「系统重复投递同一条通知」，实测这类会让同笔支付入账两次。
        val key = incoming.dedupeKey()
        val byRef = when {
            key == null -> null
            incoming.refNo != null -> txnDao.findByRefNo(book.id, incoming.refNo)
            else -> txnDao.findByExternalId(book.id, key)
        }

        // 2. 时间窗口匹配（仅在单号未命中时才查，省一次查询）
        val recent = if (byRef == null) {
            txnDao.findRecentMatching(
                bookId = book.id,
                kind = incoming.kind.name,
                amount = incoming.amountCents,
                start = incoming.time - IngestDeduplicator.WINDOW_MS,
                end = incoming.time + IngestDeduplicator.WINDOW_MS,
                anchor = incoming.time
            )
        } else null

        when (val decision = IngestDeduplicator.decide(incoming, byRef, recent)) {
            is IngestDecision.Insert -> {
                val categoryName = CategoryRules.match(
                    incoming.kind,
                    incoming.counterparty,
                    incoming.summaryText()
                )
                val category = categoryDao.find(categoryName, incoming.kind.name)
                val id = txnDao.insert(
                    Txn(
                        bookId = book.id,
                        accountId = account.id,
                        categoryId = category?.id,
                        kind = incoming.kind,
                        amount = incoming.amountCents,
                        time = incoming.time,
                        note = incoming.summaryText(),
                        counterparty = incoming.counterparty,
                        source = incoming.channel.source,
                        status = TxnStatus.PENDING,
                        externalId = key,
                        refNo = incoming.refNo
                    )
                )
                if (id == -1L) {
                    // 唯一索引拦住：外部已经导入过同一笔，视为重复
                    IngestOutcome.Duplicate(-1L)
                } else {
                    IngestOutcome.Inserted(id)
                }
            }

            is IngestDecision.Enrich -> {
                decision.counterparty?.let { txnDao.fillCounterpartyIfBlank(decision.target.id, it) }
                incoming.refNo?.let { txnDao.fillRefNoIfBlank(decision.target.id, it) }
                IngestOutcome.Enriched(decision.target.id)
            }

            is IngestDecision.Skip -> IngestOutcome.Duplicate(decision.target.id)
        }
    }

    /**
     * 记录一条「收到通知但没解析出金额」的待确认流水。
     *
     * 与 [ingest] 的区别：不做金额/方向校验，金额写 0，note 里写明待补原因。
     * 去重仍走同一套（单号 + 窗口），但因为金额是 0，窗口匹配几乎不会误命中，
     * 实际效果是「每次都留一条」，这符合预期 —— 用户能逐条看到并处理。
     *
     * @return 新建的流水 id；没有账户或账本时返回 null。
     */
    suspend fun ingestUnparsed(incoming: IncomingTxn, reason: String): Long? = db.withTransaction {
        val book = bookDao.all().firstOrNull() ?: return@withTransaction null
        val account = accountDao.firstByType(incoming.accountType.name)
            ?: return@withTransaction null

        val key = incoming.dedupeKey()
        val id = txnDao.insert(
            Txn(
                bookId = book.id,
                accountId = account.id,
                categoryId = null,
                kind = incoming.kind,
                amount = 0L,
                time = incoming.time,
                note = "【" + reason + "】" + incoming.summaryText(),
                counterparty = incoming.counterparty,
                source = incoming.channel.source,
                status = TxnStatus.PENDING,
                externalId = key,
                refNo = incoming.refNo
            )
        )
        if (id == -1L) null else id
    }

    suspend fun commitImport(
        bookId: Long,
        accountId: Long,
        rows: List<BillRow>
    ): ImportCommit = db.withTransaction {
        val accounts = accountDao.all()
        val defaultAccount = accounts.firstOrNull { it.id == accountId }
            ?: accounts.firstOrNull()
            ?: return@withTransaction ImportCommit(imported = 0, duplicates = 0)

        val accountCache = accounts.associateBy { it.name }.toMutableMap()
        var nextAccountOrder = accounts.size

        val categories = categoryDao.all()
        val categoryCache = categories.associateBy { it.kind.name + "|" + it.name }.toMutableMap()
        var expenseOrder = categories.count { it.kind == TxnKind.EXPENSE }
        var incomeOrder = categories.count { it.kind == TxnKind.INCOME }

        suspend fun resolveAccount(name: String?): Account {
            val trimmed = name?.trim()?.takeIf { it.isNotBlank() } ?: return defaultAccount
            accountCache[trimmed]?.let { return it }

            val aliasType = when (trimmed) {
                "微信", "微信支付" -> AccountType.WECHAT
                "支付宝", "支付宝账户" -> AccountType.ALIPAY
                "现金" -> AccountType.CASH
                else -> null
            }
            if (aliasType != null) {
                accounts.firstOrNull { it.type == aliasType }?.let {
                    accountCache[trimmed] = it
                    return it
                }
            }

            val draft = Account(
                name = trimmed.take(24),
                type = AccountType.OTHER,
                sortOrder = nextAccountOrder++
            )
            val id = accountDao.insert(draft)
            val stored = draft.copy(id = id)
            accountCache[trimmed] = stored
            return stored
        }

        suspend fun resolveCategory(row: BillRow): Category {
            val fromFile = row.categoryName?.trim()?.takeIf { it.isNotBlank() }
            val name = normalizeCategoryName(
                fromFile ?: CategoryRules.match(
                    row.kind,
                    row.counterparty,
                    row.note,
                    row.typeText
                )
            ).ifBlank {
                Seed.fallbackName(row.kind)
            }.take(20)
            val key = row.kind.name + "|" + name
            categoryCache[key]?.let { return it }

            val order = when (row.kind) {
                TxnKind.INCOME -> incomeOrder++
                else -> expenseOrder++
            }
            val draft = Category(
                name = name,
                iconKey = if (row.kind == TxnKind.INCOME) "more_income" else "more",
                colorIndex = Math.floorMod(name.hashCode(), CATEGORY_COLOR_COUNT),
                kind = row.kind,
                sortOrder = order
            )
            val id = categoryDao.insert(draft)
            val stored = draft.copy(id = id)
            categoryCache[key] = stored
            return stored
        }

        var imported = 0
        var duplicates = 0

        rows.forEach { row ->
            val category = resolveCategory(row)
            val id = txnDao.insert(
                Txn(
                    bookId = bookId,
                    accountId = resolveAccount(row.accountName).id,
                    categoryId = category.id,
                    kind = row.kind,
                    amount = row.amountCents,
                    time = row.time,
                    note = row.note,
                    counterparty = row.counterparty,
                    source = TxnSource.IMPORT,
                    externalId = row.externalId
                )
            )
            if (id == -1L) duplicates++ else imported++
        }
        ImportCommit(imported = imported, duplicates = duplicates)
    }

    // ---- 回收站 ----

    fun observeRecycled(): Flow<List<Txn>> = txnDao.observeRecycled()

    suspend fun restoreTxn(id: Long) = txnDao.restore(id)

    suspend fun purgeTxn(id: Long) = txnDao.purge(id)

    suspend fun purgeAllRecycled() = txnDao.purgeAllRecycled()

    suspend fun recycledCount(): Int = txnDao.recycledCount()

    // ---- 搜索 ----

    fun search(
        bookId: Long,
        keyword: String,
        kind: TxnKind?,
        start: Long,
        end: Long,
        accountId: Long?,
        categoryId: Long?
    ): Flow<List<Txn>> {
        val kw = keyword.trim()
        // LIKE 的通配符要在这里拼：SQL 里拼接会让 Room 的参数绑定失效。
        return txnDao.search(
            bookId = bookId,
            keyword = kw,
            pattern = "%" + kw + "%",
            kind = kind?.name,
            start = start,
            end = end,
            accountId = accountId,
            categoryId = categoryId
        )
    }

    /** 导出用：一次拿全量（含回收站外的全部账本范围由调用方决定）。 */
    suspend fun txnsForExport(bookId: Long, start: Long, end: Long): List<Txn> =
        txnDao.listForExport(bookId, start, end)

    private fun normalizeCategoryName(value: String): String {
        val first = value.split('/', '>', '|', '\\', '＞', '、', '，')
            .map { it.trim() }
            .firstOrNull { it.isNotBlank() }
        return first ?: value.trim()
    }
}

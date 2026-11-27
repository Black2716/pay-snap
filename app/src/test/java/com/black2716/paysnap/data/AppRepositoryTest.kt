/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: AppRepositoryTest.kt
 * 说明: 仓储层业务规则测试（内存 Room + Robolectric）
 */

package com.black2716.paysnap.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.black2716.paysnap.importer.BillRow
import com.black2716.paysnap.ingest.IngestChannel
import com.black2716.paysnap.ingest.IngestDeduplicator
import com.black2716.paysnap.ingest.IncomingTxn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

/**
 * 仓储层是三条录入通道（手记 / 导入 / 通知）的唯一汇合点，
 * 也是余额汇总、幂等导入、通知去重这些"算错了很难发现"的规则所在地。
 * 原先零测试，这里用内存数据库覆盖核心不变量。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class AppRepositoryTest {

    private lateinit var db: AppDatabase
    private lateinit var repo: AppRepository

    /** 固定时间锚点，避免测试依赖「当前时间」而偶发失败。 */
    private val TEST_TIME = 1_700_000_000_000L

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java
        ).allowMainThreadQueries().build()
        repo = AppRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun row(
        amount: Long,
        kind: TxnKind = TxnKind.EXPENSE,
        time: Long = 1_700_000_000_000,
        externalId: String = "import:test-${amount}-${kind.name}",
        accountName: String? = null,
        categoryName: String? = null,
        counterparty: String = ""
    ) = BillRow(
        time = time,
        amountCents = amount,
        kind = kind,
        counterparty = counterparty,
        note = "",
        typeText = "",
        externalId = externalId,
        categoryName = categoryName,
        accountName = accountName
    )

    @Test
    fun `seed creates one book all preset accounts and categories`() = runTest {
        repo.seedIfNeeded()

        val books = repo.observeBooks().first()
        val accounts = repo.observeAccounts().first()
        val categories = repo.observeCategories().first()

        assertEquals(1, books.size)
        assertEquals(Seed.DEFAULT_BOOK_NAME, books.single().name)
        // 预设账户含支付宝/微信钱包/云闪付/银行卡/现金
        assertEquals(Seed.accounts.size, accounts.size)
        assertEquals(Seed.categories.size, categories.size)
        assertTrue(categories.all { it.isPreset })
    }

    @Test
    fun `seed runs only once`() = runTest {
        repo.seedIfNeeded()
        repo.seedIfNeeded()
        assertEquals(1, repo.observeBooks().first().size)
        assertEquals(Seed.accounts.size, repo.observeAccounts().first().size)
    }

    @Test
    fun `balance is derived from transactions and excludes pending`() = runTest {
        repo.seedIfNeeded()
        val bookId = repo.firstBookId()!!
        val alipay = repo.observeAccounts().first().first { it.type == AccountType.ALIPAY }

        repo.insertTxn(
            Txn(bookId = bookId, accountId = alipay.id, kind = TxnKind.EXPENSE, amount = 1_250, time = 1)
        )
        repo.insertTxn(
            Txn(bookId = bookId, accountId = alipay.id, kind = TxnKind.INCOME, amount = 5_000, time = 2)
        )
        // 待确认的通知流水不能影响余额
        repo.insertTxn(
            Txn(
                bookId = bookId,
                accountId = alipay.id,
                kind = TxnKind.EXPENSE,
                amount = 9_999,
                time = 3,
                status = TxnStatus.PENDING
            )
        )

        val delta = repo.observeAccountDeltas().first().first { it.accountId == alipay.id }
        assertEquals(5_000L - 1_250L, delta.delta)
    }

    @Test
    fun `transfer moves money between two accounts without touching totals`() = runTest {
        repo.seedIfNeeded()
        val bookId = repo.firstBookId()!!
        val accounts = repo.observeAccounts().first()
        val from = accounts.first { it.type == AccountType.ALIPAY }
        val to = accounts.first { it.type == AccountType.BANK }

        repo.insertTxn(
            Txn(
                bookId = bookId,
                accountId = from.id,
                toAccountId = to.id,
                kind = TxnKind.TRANSFER,
                amount = 3_000,
                time = 1
            )
        )

        val deltas = repo.observeAccountDeltas().first().associate { it.accountId to it.delta }
        assertEquals(-3_000L, deltas[from.id])
        assertEquals(3_000L, deltas[to.id])
    }

    @Test
    fun `import is idempotent for the same file`() = runTest {
        repo.seedIfNeeded()
        val bookId = repo.firstBookId()!!
        val accountId = repo.observeAccounts().first().first().id
        val rows = listOf(row(1_250, externalId = "import:a"), row(800, externalId = "import:b"))

        val first = repo.commitImport(bookId, accountId, rows)
        val second = repo.commitImport(bookId, accountId, rows)

        assertEquals(2, first.imported)
        assertEquals(0, first.duplicates)
        assertEquals(0, second.imported)
        assertEquals(2, second.duplicates)
    }

    @Test
    fun `import creates missing account and category by name`() = runTest {
        repo.seedIfNeeded()
        val bookId = repo.firstBookId()!!
        val accountId = repo.observeAccounts().first().first().id

        repo.commitImport(
            bookId,
            accountId,
            listOf(row(500, externalId = "import:x", accountName = "某银行", categoryName = "宠物/猫粮"))
        )

        val accounts = repo.observeAccounts().first()
        val created = accounts.first { it.name == "某银行" }
        assertEquals(AccountType.OTHER, created.type)

        val categories = repo.observeCategories().first()
        // 「宠物/猫粮」按 '/' 取首段，落到已存在的预设分类「宠物」上
        assertTrue(categories.any { it.name == "宠物" })
        assertFalse(categories.any { it.name == "宠物/猫粮" })
    }

    @Test
    fun `import without external id hashes content so reimport dedupes`() = runTest {
        repo.seedIfNeeded()
        val bookId = repo.firstBookId()!!
        val accountId = repo.observeAccounts().first().first().id
        val rows = listOf(row(1_000, externalId = "import:${"1".repeat(40)}"))

        repo.commitImport(bookId, accountId, rows)
        val again = repo.commitImport(bookId, accountId, rows)

        assertEquals(0, again.imported)
        assertEquals(1, again.duplicates)
    }

    @Test
    fun `deleting the last book is refused`() = runTest {
        repo.seedIfNeeded()
        val only = repo.firstBookId()!!
        assertFalse(repo.deleteBook(only))
        assertEquals(1, repo.observeBooks().first().size)
    }

    @Test
    fun `deleting a book removes its transactions`() = runTest {
        repo.seedIfNeeded()
        val first = repo.firstBookId()!!
        val second = repo.addBook("工作账本")
        repo.insertTxn(
            Txn(bookId = second, accountId = 1, kind = TxnKind.EXPENSE, amount = 100, time = 1)
        )

        assertTrue(repo.deleteBook(second))
        assertNull(db.txnDao().byId(1))
        assertNotNull(repo.observeBooks().first().firstOrNull { it.id == first })
    }

    @Test
    fun `account with transactions cannot be deleted`() = runTest {
        repo.seedIfNeeded()
        val bookId = repo.firstBookId()!!
        val account = repo.observeAccounts().first().first()
        repo.insertTxn(
            Txn(bookId = bookId, accountId = account.id, kind = TxnKind.EXPENSE, amount = 100, time = 1)
        )
        assertFalse(repo.deleteAccount(account.id))
    }

    @Test
    fun `category with transactions cannot be deleted`() = runTest {
        repo.seedIfNeeded()
        val bookId = repo.firstBookId()!!
        val account = repo.observeAccounts().first().first()
        val category = repo.observeCategories().first().first()
        repo.insertTxn(
            Txn(
                bookId = bookId,
                accountId = account.id,
                categoryId = category.id,
                kind = TxnKind.EXPENSE,
                amount = 100,
                time = 1
            )
        )
        assertFalse(repo.deleteCategory(category.id))
    }

    @Test
    fun `pending transaction becomes confirmed and then counts`() = runTest {
        repo.seedIfNeeded()
        val bookId = repo.firstBookId()!!
        val account = repo.observeAccounts().first().first()
        val id = repo.insertTxn(
            Txn(
                bookId = bookId,
                accountId = account.id,
                kind = TxnKind.EXPENSE,
                amount = 700,
                time = 1,
                status = TxnStatus.PENDING
            )
        )

        assertEquals(1, repo.observePending().first().size)
        repo.confirmPending(id)
        assertEquals(0, repo.observePending().first().size)

        val delta = repo.observeAccountDeltas().first().first { it.accountId == account.id }
        assertEquals(-700L, delta.delta)
    }

    @Test
    fun `discarding a pending transaction leaves no trace`() = runTest {
        repo.seedIfNeeded()
        val bookId = repo.firstBookId()!!
        val account = repo.observeAccounts().first().first()
        val id = repo.insertTxn(
            Txn(
                bookId = bookId,
                accountId = account.id,
                kind = TxnKind.EXPENSE,
                amount = 700,
                time = 1,
                status = TxnStatus.PENDING
            )
        )

        repo.discardPending(id)
        assertEquals(0, repo.observePending().first().size)
        assertNull(db.txnDao().byId(id))
    }

    private fun notification(
        amount: Long = 1_500,
        kind: TxnKind = TxnKind.EXPENSE,
        accountType: AccountType = AccountType.WECHAT,
        text: String = "微信支付 15.00",
        refNo: String? = null,
        time: Long = TEST_TIME
    ) = IncomingTxn(
        channel = IngestChannel.NOTIFICATION,
        amountCents = amount,
        kind = kind,
        accountType = accountType,
        rawText = text,
        refNo = refNo,
        time = time
    )

    private fun sms(
        amount: Long = 1_500,
        kind: TxnKind = TxnKind.EXPENSE,
        accountType: AccountType = AccountType.WECHAT,
        text: String = "您有一笔支出 15.00 元",
        refNo: String? = null,
        time: Long = TEST_TIME + 30_000
    ) = IncomingTxn(
        channel = IngestChannel.SMS,
        amountCents = amount,
        kind = kind,
        accountType = accountType,
        rawText = text,
        refNo = refNo,
        time = time
    )

    @Test
    fun `notification ingest creates pending transaction`() = runTest {
        repo.seedIfNeeded()

        val outcome = repo.ingest(notification())

        assertTrue(outcome is IngestOutcome.Inserted)
        val pending = repo.observePending().first().single()
        assertEquals(TxnSource.NOTIFICATION, pending.source)
        assertEquals(TxnStatus.PENDING, pending.status)
        assertEquals(1_500L, pending.amount)
    }

    @Test
    fun `notification ingest auto categorizes by merchant keyword`() = runTest {
        repo.seedIfNeeded()

        repo.ingest(notification(amount = 3_850, accountType = AccountType.ALIPAY, text = "肯德基订单 38.50 元"))

        val pending = repo.observePending().first().single()
        val category = repo.observeCategories().first().first { it.id == pending.categoryId }
        assertEquals("餐饮", category.name)
    }

    @Test
    fun `notification ingest reports missing account instead of inserting`() = runTest {
        repo.seedIfNeeded()
        val cash = repo.observeAccounts().first().first { it.type == AccountType.CASH }
        repo.deleteAccount(cash.id)

        val outcome = repo.ingest(notification(accountType = AccountType.CASH))

        assertTrue(outcome is IngestOutcome.NoAccount)
        assertEquals(0, repo.observePending().first().size)
    }

    @Test
    fun `same payment from notification then sms is recorded once`() = runTest {
        repo.seedIfNeeded()

        val first = repo.ingest(notification(amount = 1_500))
        val second = repo.ingest(sms(amount = 1_500))

        assertTrue(first is IngestOutcome.Inserted)
        assertTrue(second is IngestOutcome.Duplicate)
        assertEquals(1, repo.observePending().first().size)
    }

    @Test
    fun `sms arriving first then notification enriches counterparty`() = runTest {
        repo.seedIfNeeded()

        repo.ingest(sms(amount = 2_000, accountType = AccountType.ALIPAY, time = TEST_TIME))
        val outcome = repo.ingest(
            notification(
                amount = 2_000,
                accountType = AccountType.ALIPAY,
                text = "美团 20.00 元",
                time = TEST_TIME + 60_000
            ).copy(counterparty = "美团")
        )

        assertTrue(outcome is IngestOutcome.Enriched)
        val pending = repo.observePending().first().single()
        assertEquals("美团", pending.counterparty)
    }

    @Test
    fun `same ref no deduplicates across channels regardless of time`() = runTest {
        repo.seedIfNeeded()

        repo.ingest(notification(amount = 5_000, refNo = "202610301234", time = TEST_TIME))
        val outcome = repo.ingest(
            sms(amount = 5_000, refNo = "202610301234", time = TEST_TIME + 3 * 60 * 60 * 1000L)
        )

        assertTrue(outcome is IngestOutcome.Duplicate)
        assertEquals(1, repo.observePending().first().size)
    }

    @Test
    fun `different amounts stay separate`() = runTest {
        repo.seedIfNeeded()

        repo.ingest(notification(amount = 1_500, time = TEST_TIME))
        repo.ingest(sms(amount = 1_800, time = TEST_TIME + 10_000))

        assertEquals(2, repo.observePending().first().size)
    }

    @Test
    fun `outside the window stays separate`() = runTest {
        repo.seedIfNeeded()

        repo.ingest(notification(amount = 1_500, time = TEST_TIME))
        repo.ingest(sms(amount = 1_500, time = TEST_TIME + IngestDeduplicator.WINDOW_MS + 1))

        assertEquals(2, repo.observePending().first().size)
    }
}

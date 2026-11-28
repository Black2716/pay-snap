/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: TxnCsvTest.kt
 * 说明: 导出 CSV 的格式约束
 */

package com.black2716.paysnap.export

import com.black2716.paysnap.data.Txn
import com.black2716.paysnap.data.TxnKind
import com.black2716.paysnap.data.TxnSource
import com.black2716.paysnap.data.TxnStatus
import com.black2716.paysnap.importer.CsvParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TxnCsvTest {

    private fun txn(
        id: Long = 1L,
        kind: TxnKind = TxnKind.EXPENSE,
        amount: Long = 3850,
        time: Long = 1_764_297_600_000L,
        note: String = "午饭",
        counterparty: String = "星巴克",
        categoryId: Long? = 7L,
        accountId: Long = 2L,
        toAccountId: Long? = null
    ) = Txn(
        id = id,
        bookId = 1L,
        accountId = accountId,
        toAccountId = toAccountId,
        categoryId = categoryId,
        kind = kind,
        amount = amount,
        time = time,
        note = note,
        counterparty = counterparty,
        source = TxnSource.MANUAL,
        status = TxnStatus.CONFIRMED
    )

    private val dq = '"'

    @Test
    fun amountHasNoThousandSeparator() {
        assertEquals("1234.00", TxnCsv.amountLabel(123_400))
        assertEquals("0.05", TxnCsv.amountLabel(5))
        assertEquals("5000.00", TxnCsv.amountLabel(500_000))
    }

    @Test
    fun kindLabelIsChinese() {
        assertEquals("支出", TxnCsv.kindLabel(TxnKind.EXPENSE))
        assertEquals("收入", TxnCsv.kindLabel(TxnKind.INCOME))
        assertEquals("转账", TxnCsv.kindLabel(TxnKind.TRANSFER))
    }

    @Test
    fun commaTriggersQuotes() {
        assertEquals(dq + "a,b" + dq, TxnCsv.escape("a,b"))
        assertEquals("普通", TxnCsv.escape("普通"))
    }

    @Test
    fun quotesAreDoubled() {
        assertEquals(dq + "a" + dq + dq + "b" + dq, TxnCsv.escape("a" + dq + "b"))
    }

    @Test
    fun newlineTriggersQuotes() {
        val input = "第一行\n第二行"
        assertEquals(dq + input + dq, TxnCsv.escape(input))
    }

    @Test
    fun firstLineIsHeaderWithBom() {
        val text = TxnCsv.build(listOf(txn()), { "餐饮" }, { "支付宝" })
        assertTrue(text.startsWith("\uFEFF"))
        val firstLine = text.removePrefix("\uFEFF").lineSequence().first()
        assertEquals("日期时间,收支类型,金额,分类,账户名称,备注,对方", firstLine)
    }

    @Test
    fun outputCanBeParsedBackByOwnParser() {
        val text = TxnCsv.build(
            listOf(
                txn(id = 1, kind = TxnKind.EXPENSE, amount = 3850),
                txn(id = 2, kind = TxnKind.INCOME, amount = 500_000)
            ),
            { "餐饮" },
            { "支付宝" }
        )
        val table = CsvParser.parse(text)
        assertEquals(3, table.size)
        assertEquals("日期时间", table[0][0])
        assertEquals("支出", table[1][1])
        assertEquals("38.50", table[1][2])
        assertEquals("收入", table[2][1])
        assertEquals("5000.00", table[2][2])
    }

    @Test
    fun transferWritesTargetAccountInCounterpartyColumn() {
        val cells = TxnCsv.row(
            txn = txn(kind = TxnKind.TRANSFER, toAccountId = 3L, counterparty = "自己"),
            categoryName = null,
            accountName = "支付宝",
            toAccountName = "银行卡"
        )
        assertEquals("转账", cells[1])
        assertEquals("银行卡", cells[6])
    }

    @Test
    fun missingCategoryBecomesEmptyCell() {
        val cells = TxnCsv.row(txn(categoryId = null), null, "现金")
        assertEquals("", cells[3])
    }
}

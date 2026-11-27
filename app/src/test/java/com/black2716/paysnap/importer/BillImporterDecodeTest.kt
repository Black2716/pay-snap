/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-26
 * 协议: Apache License 2.0
 *
 * 文件: BillImporterDecodeTest.kt
 * 说明: 账单文本解码与列匹配的单元测试
 */

package com.black2716.paysnap.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 覆盖 `BillImporter.decode` 与 `GenericBillParser` 的表头匹配优先级。
 *
 * 解码是导入链路的第一道坎：支付宝/微信的导出文件既可能是带 BOM 的 UTF-8，
 * 也可能是 GBK，一旦解错就是满屏乱码且无法再往下解析。
 */
class BillImporterDecodeTest {

    @Test
    fun `utf8 with bom drops the marker`() {
        val text = "交易时间,金额\n2026-10-30 12:00:00,10.00"
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + text.toByteArray()
        assertEquals(text, BillImporter.decode(bytes))
    }

    @Test
    fun `plain utf8 decodes as is`() {
        val text = "备注,金额\n午餐,10.00"
        assertEquals(text, BillImporter.decode(text.toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun `gbk bytes fall back to gbk`() {
        val text = "备注,金额\n午餐,10.00"
        val gbk = text.toByteArray(charset("GBK"))
        assertEquals(text, BillImporter.decode(gbk))
    }

    @Test
    fun `exact column wins over longer prefix column`() {
        // 「金额说明」也能前缀命中「金额」，但精确相等的「金额」必须优先
        val csv = """
            日期,金额说明,金额,备注
            2026-10-30,说明文字,12.50,午餐
        """.trimIndent()

        val parsed = BillImporter.parse(csv, "账单.csv")

        assertEquals(1, parsed.rows.size)
        assertEquals(1_250L, parsed.rows.single().amountCents)
    }

    @Test
    fun `prefixed header still matches when no exact column exists`() {
        // 国产导出常见「金额(元)」这类带单位的表头，必须仍能识别
        val csv = """
            交易时间,金额(元),收/支,交易对方,商品说明
            2026-10-30 12:00:00,38.50,支出,肯德基,午餐
        """.trimIndent()

        val parsed = BillImporter.parse(csv, "账单.csv")

        assertEquals(1, parsed.rows.size)
        assertEquals(3_850L, parsed.rows.single().amountCents)
        assertTrue(parsed.sourceLabel.isNotBlank())
    }
}

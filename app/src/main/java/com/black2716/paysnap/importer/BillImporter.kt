/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-01
 * 协议: Apache License 2.0
 *
 * 文件: BillImporter.kt
 * 说明: 支付宝、微信与第三方应用账单文件解析
 */

package com.black2716.paysnap.importer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.black2716.paysnap.data.TxnKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

object BillImporter {

    private const val MAX_FILE_BYTES = 50L * 1024 * 1024

    suspend fun load(context: Context, uri: Uri, password: String): ParsedBill =
        withContext(Dispatchers.IO) {
            val name = queryName(context, uri) ?: "账单文件"
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw BillImportException("无法读取这个文件，请重新选择")
            if (bytes.size > MAX_FILE_BYTES) {
                throw BillImportException("账单文件太大，请拆分后再导入")
            }

            val text = if (isZip(bytes)) {
                extractText(context, bytes, password)
            } else {
                decode(bytes)
            }
            parse(text, name)
        }

    private fun queryName(context: Context, uri: Uri): String? =
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(0)
                } else null
            }
        }.getOrNull()

    private fun isZip(bytes: ByteArray): Boolean =
        bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()

    /**
     * 解包带密码的账单 ZIP。
     *
     * 临时文件用 [File.createTempFile] 生成：同一毫秒内两次导入不会互相覆盖
     * （原实现用时间戳拼文件名，理论上存在碰撞）。清理放在 finally，
     * 且删除失败不影响导入结果——缓存目录由系统在空间不足时回收。
     */
    private fun extractText(context: Context, bytes: ByteArray, password: String): String {
        val temp = File.createTempFile("bill_", ".zip", context.cacheDir)
        try {
            temp.writeBytes(bytes)
            ZipFile(temp).use { zip ->
                if (zip.isEncrypted) {
                    if (password.isBlank()) {
                        throw BillImportException(
                            "这个压缩包有密码。微信账单的解压密码会通过微信服务通知发给你，查看后填进来再试一次。"
                        )
                    }
                    zip.setPassword(password.toCharArray())
                }
                val header = zip.fileHeaders.firstOrNull {
                    !it.isDirectory &&
                        (it.fileName.endsWith(".csv", ignoreCase = true) ||
                            it.fileName.endsWith(".json", ignoreCase = true))
                } ?: throw BillImportException(
                    "压缩包里没有找到 CSV 或 JSON 账单。Excel 文件请先另存为 CSV。"
                )
                val contentBytes = zip.getInputStream(header).use { it.readBytes() }
                return decode(contentBytes)
            }
        } catch (e: BillImportException) {
            throw e
        } catch (e: ZipException) {
            throw BillImportException("压缩包打开失败，密码可能不正确，请重新输入")
        } catch (e: Exception) {
            throw BillImportException("解压账单失败，请确认文件没有损坏")
        } finally {
            // 忽略删除失败：临时文件位于 cacheDir，系统会在存储紧张时回收。
            runCatching { temp.delete() }
        }
    }

    internal fun decode(bytes: ByteArray): String {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
        }
        val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return runCatching { decoder.decode(ByteBuffer.wrap(bytes)).toString() }
            .getOrElse { String(bytes, charset("GBK")) }
    }

    internal fun parse(text: String, fileName: String): ParsedBill {
        if (text.isBlank()) throw BillImportException("账单文件是空的")

        val trimmed = text.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            return GenericBillParser.parseJson(trimmed, fileName)
        }

        val table = CsvParser.parse(text)
        val headerIndex = table.indexOfFirst { row ->
            row.firstOrNull()?.trim() == "交易时间"
        }
        if (headerIndex >= 0) {
            val header = table[headerIndex].map { it.trim() }
            val isPaymentBill = header.any { it.startsWith("收/支") } &&
                header.any { it.startsWith("金额") }
            if (isPaymentBill) {
                return parsePaymentBill(table, headerIndex, header)
            }
        }

        return GenericBillParser.parseCsv(table, fileName)
    }

    private fun parsePaymentBill(
        table: List<List<String>>,
        headerIndex: Int,
        header: List<String>
    ): ParsedBill {
        fun col(vararg names: String): Int =
            header.indexOfFirst { cell -> names.any { cell.startsWith(it) } }

        val timeCol = col("交易时间")
        val directionCol = col("收/支")
        val amountCol = col("金额")
        val partyCol = col("交易对方")
        val noteCol = col("商品说明", "商品")
        val orderCol = col("交易订单号", "交易单号")
        val statusCol = col("当前状态", "交易状态")
        val typeCol = col("交易分类", "交易类型")

        if (timeCol < 0 || directionCol < 0 || amountCol < 0) {
            throw BillImportException("账单格式不完整，缺少时间、收支或金额列")
        }

        val isAlipay = header.any { it.startsWith("交易订单号") || it.startsWith("交易分类") }
        val sourceLabel = when {
            isAlipay -> "支付宝账单"
            header.any { it.startsWith("交易单号") } -> "微信账单"
            else -> "账单"
        }

        val rows = ArrayList<BillRow>()
        var skipped = 0

        for (index in headerIndex + 1 until table.size) {
            val row = table[index]
            if (row.all { it.isBlank() }) continue

            val time = BillValues.parseTime(row.getOrNull(timeCol).orEmpty()) ?: continue
            val direction = row.getOrNull(directionCol)?.trim().orEmpty()
            val kind = when (direction) {
                "支出" -> TxnKind.EXPENSE
                "收入" -> TxnKind.INCOME
                else -> {
                    skipped++
                    continue
                }
            }
            val amount = BillValues.parseAmount(row.getOrNull(amountCol).orEmpty())
            if (amount == null || amount <= 0) {
                skipped++
                continue
            }
            val status = row.getOrNull(statusCol)?.trim().orEmpty()
            if (status.contains("退款") || status.contains("关闭") ||
                status.contains("失败") || status.contains("取消")
            ) {
                skipped++
                continue
            }

            val party = row.getOrNull(partyCol)?.trim().orEmpty()
            val goods = row.getOrNull(noteCol)?.trim().orEmpty()
            val typeText = row.getOrNull(typeCol)?.trim().orEmpty()
            val orderId = row.getOrNull(orderCol)?.trim().orEmpty()

            val externalId = if (orderId.isNotBlank()) {
                "bill:$orderId"
            } else {
                "bill:" + BillValues.sha1("$time|$party|$goods|$amount|$kind")
            }

            rows += BillRow(
                time = time,
                amountCents = amount,
                kind = kind,
                counterparty = party,
                note = goods,
                typeText = typeText,
                externalId = externalId
            )
        }

        if (rows.isEmpty()) {
            throw BillImportException("账单里没有可以导入的收支记录")
        }
        return ParsedBill(rows = rows, skipped = skipped, sourceLabel = sourceLabel)
    }
}

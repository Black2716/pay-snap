/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-01
 * 协议: Apache License 2.0
 *
 * 文件: CsvParser.kt
 * 说明: CSV 文本解析
 */

package com.black2716.paysnap.importer

object CsvParser {

    fun parse(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        val row = ArrayList<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                inQuotes -> {
                    if (c == '"') {
                        if (i + 1 < text.length && text[i + 1] == '"') {
                            cell.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        cell.append(c)
                    }
                }

                c == '"' -> inQuotes = true
                c == ',' -> {
                    row.add(cell.toString())
                    cell.clear()
                }

                c == '\r' -> Unit
                c == '\n' -> {
                    row.add(cell.toString())
                    cell.clear()
                    rows.add(ArrayList(row))
                    row.clear()
                }

                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            row.add(cell.toString())
            rows.add(ArrayList(row))
        }
        return rows
    }
}

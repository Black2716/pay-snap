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
        // 导出的 CSV 开头带 UTF-8 BOM（Excel 靠它认出编码），
        // 但 BOM 会粘在第一个单元格里，让「日期时间」变成 "﻿日期时间"，
        // 表头就再也匹配不上别名表了。在这里统一剥掉。
        val src = text.removePrefix("\uFEFF")
        val rows = ArrayList<List<String>>()
        val row = ArrayList<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < src.length) {
            val c = src[i]
            when {
                inQuotes -> {
                    if (c == '"') {
                        if (i + 1 < src.length && src[i + 1] == '"') {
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

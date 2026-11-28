/*
 * PaySnap - 本地记账应用
 *
 * 作者: heziming
 * 原始作者: StarLeaf·Roxy (星河一叶Roxy) — Apache-2.0 要求保留署名
 * 邮箱: 1426574204@qq.com
 * 日期: 2026-11-28
 * 协议: Apache License 2.0
 *
 * 文件: TxnExporter.kt
 * 说明: 把导出的 CSV 落盘并包装成分享 Intent
 */

package com.black2716.paysnap.export

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/**
 * 导出文件的落盘与分享。
 *
 * 落在 `cacheDir/exports/` 而不是外部存储：不用申请任何存储权限，
 * 用户通过分享（微信 / 邮件 / 存到文件）把它拿出来，剩下的交给系统清理。
 *
 * 对应的 FileProvider 路径必须在 `res/xml/file_paths.xml` 里声明 ——
 * 没声明时 `FileProvider.getUriForFile` 会抛 IllegalArgumentException，
 * 而如果调用处用 runCatching 吞掉异常，用户看到的就是「点了导出没反应」。
 */
object TxnExporter {

    private const val DIR = "exports"

    /**
     * 写文件并返回它。
     *
     * 每次都先清掉旧文件：导出是「生成一份拿去分享」，不是归档；
     * 留着只会让缓存目录越积越多，用户也不会去手动清理。
     */
    fun write(context: Context, fileName: String, text: String): File {
        val dir = File(context.cacheDir, DIR)
        dir.listFiles()?.forEach { it.delete() }
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, sanitize(fileName))
        file.writeText(text, Charsets.UTF_8)
        return file
    }

    /** 文件名去掉路径分隔符与 Windows 非法字符，否则分享时对方可能存不下来。 */
    fun sanitize(name: String): String {
        val cleaned = name.map { ch ->
            if (ch in "\\/:*?\"<>|" || ch.code < 0x20) '_' else ch
        }.joinToString("")
        return cleaned.ifBlank { "paysnap.csv" }
    }

    /** 分享 Intent。type 用 text/csv，微信与邮件客户端都能直接识别成表格文件。 */
    fun shareIntent(context: Context, file: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.nameWithoutExtension)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}

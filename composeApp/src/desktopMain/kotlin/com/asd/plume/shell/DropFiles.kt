package com.asd.plume.shell

import java.io.File

/**
 * 拖入文件的过滤规则（design D27）。
 *
 * 只接受 Markdown 文件：`.md` 是主格式，另外三种是 CommonMark 生态里常见的同义扩展名。
 * 过滤保持纯函数（只依赖 [File.isFile] / [File.extension]），桌面端真机拖拽与单测共用同一份判断。
 */
object DropFiles {

    val MARKDOWN_EXTENSIONS: Set<String> = setOf("md", "markdown", "mdown", "mkd")

    fun isMarkdown(file: File): Boolean =
        file.isFile && file.extension.lowercase() in MARKDOWN_EXTENSIONS

    /**
     * 按输入顺序去重后只保留真实存在的 Markdown 文件。
     * 不存在/目录/其它扩展名一律丢弃——真正的导入解析在 t3 的打开通道里做，这里不重复。
     */
    fun markdownOnly(paths: List<String>): List<String> = paths
        .asSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .filter { isMarkdown(File(it)) }
        .toList()

    /** 拖入内容里被拒绝的条目数（用于「只支持 .md」的一次性提示）。 */
    fun rejectedCount(paths: List<String>): Int {
        val cleaned = paths.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        return cleaned.count { !isMarkdown(File(it)) }
    }
}

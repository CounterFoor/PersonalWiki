package com.asd.plume.ui.source

import androidx.compose.runtime.staticCompositionLocalOf

/** 从本地文件导入到资料库的一份资料；引用脚注仍按 [filename] 匹配。 */
data class ImportedSource(
    val filename: String,
    val fileType: String,
    val pageCount: Int,
    val content: String,
    val pdfPath: String? = null
)

/**
 * 平台文件能力：PDF 预览渲染、TXT 读写、系统文件选择器。
 *
 * 桌面端由 PDFBox + Swing 文件选择器实现（desktopMain 的 DesktopSourceFiles），
 * 通过 [LocalSourceFileService] 注入；其余平台为 null，界面退化为可检索的文本摘录。
 */
interface SourceFileService {
    val supportsPdfPreview: Boolean

    /** 打开系统文件选择器；取消返回 null。 */
    fun pickFile(kinds: List<String>): String?

    /** sourceId 关联的本地 PDF 绝对路径；没有关联过返回 null。 */
    fun linkedPdf(sourceId: String): String?

    /** 记住 sourceId 对应的本地 PDF（跨启动保留）。 */
    fun linkPdf(sourceId: String, path: String)

    /** 本地 PDF 的页数；文件缺失或损坏返回 0。 */
    fun pdfPageCount(path: String): Int

    /** 渲染 PDF 的第 [pageIndex] 页（0 起）为 PNG 字节；失败返回 null。 */
    fun renderPdfPage(path: String, pageIndex: Int, widthPx: Int): ByteArray?

    /** 抽取 PDF 的纯文本（用于搜索与摘录）。 */
    fun extractPdfText(path: String): String

    /** 读文本文件（UTF-8，失败回退 GB18030）。 */
    fun readTextFile(path: String): String?

    /** 读取并解析一个待导入文件；不支持的格式返回 null。 */
    fun importFile(path: String): ImportedSource?
}

val LocalSourceFileService = staticCompositionLocalOf<SourceFileService?> { null }

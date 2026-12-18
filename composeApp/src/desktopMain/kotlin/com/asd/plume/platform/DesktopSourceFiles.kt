package com.asd.plume.platform

import com.asd.plume.ui.source.ImportedSource
import com.asd.plume.ui.source.SourceFileService
import org.apache.pdfbox.Loader
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.rendering.PDFRenderer
import org.apache.pdfbox.text.PDFTextStripper
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.prefs.Preferences
import javax.imageio.ImageIO
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import javax.swing.filechooser.FileNameExtensionFilter

/**
 * 桌面端资料文件能力（PDFBox + Swing 文件选择器）。
 *
 * - PDF：按页渲染成 PNG、抽取文本、统计页数；
 * - TXT：按 UTF-8（失败回退 GB18030）读取，编辑后由资料库保存正文；
 * - 关联的本地 PDF 路径记在用户首选项里（按 sourceId），跨启动保留。
 */
class DesktopSourceFiles : SourceFileService {
    private val prefs: Preferences = Preferences.userRoot().node("com/asd/plume/desktop/sources")

    override val supportsPdfPreview: Boolean = true

    override fun pickFile(kinds: List<String>): String? {
        var picked: String? = null
        val task = Runnable {
            val chooser = JFileChooser()
            chooser.dialogTitle = "选择" + kinds.joinToString(" / ") { it.uppercase() } + " 文件"
            if (kinds.isNotEmpty()) {
                chooser.fileFilter = FileNameExtensionFilter(
                    kinds.joinToString("、") { it.uppercase() } + " 文件",
                    *kinds.toTypedArray()
                )
            }
            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                picked = chooser.selectedFile?.absolutePath
            }
        }
        if (SwingUtilities.isEventDispatchThread()) task.run() else SwingUtilities.invokeAndWait(task)
        return picked
    }

    private fun key(sourceId: String): String = "pdf." + sourceId.take(70)

    override fun linkedPdf(sourceId: String): String? = prefs.get(key(sourceId), null)?.takeIf { it.isNotBlank() }

    override fun linkPdf(sourceId: String, path: String) {
        prefs.put(key(sourceId), path)
    }

    override fun pdfPageCount(path: String): Int = runCatching {
        Loader.loadPDF(File(path)).use { doc -> doc.numberOfPages }
    }.getOrDefault(0)

    override fun renderPdfPage(path: String, pageIndex: Int, widthPx: Int): ByteArray? = runCatching {
        Loader.loadPDF(File(path)).use { doc ->
            if (pageIndex !in 0 until doc.numberOfPages) return@use null
            val crop = doc.getPage(pageIndex).cropBox
            val scale = (widthPx.toFloat() / crop.width.coerceAtLeast(1f)).coerceIn(0.3f, 4.5f)
            val image = PDFRenderer(doc).renderImage(pageIndex, scale, ImageType.RGB)
            val out = ByteArrayOutputStream()
            ImageIO.write(image, "png", out)
            out.toByteArray()
        }
    }.getOrNull()

    override fun extractPdfText(path: String): String = runCatching {
        Loader.loadPDF(File(path)).use { doc -> PDFTextStripper().getText(doc) }
    }.getOrDefault("")

    override fun readTextFile(path: String): String? = runCatching {
        val bytes = File(path).readBytes()
        val text = decodeUtf8(bytes) ?: String(bytes, Charset.forName("GB18030"))
        text.removePrefix("\uFEFF")
    }.getOrNull()

    private fun decodeUtf8(bytes: ByteArray): String? = try {
        StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    } catch (_: CharacterCodingException) {
        null
    }

    override fun importFile(path: String): ImportedSource? {
        val file = File(path)
        if (!file.isFile) return null
        return when (file.extension.lowercase()) {
            "txt", "text", "md" -> ImportedSource(
                filename = file.name,
                fileType = "txt",
                pageCount = 1,
                content = readTextFile(path) ?: return null
            )
            "pdf" -> {
                val pages = pdfPageCount(path)
                if (pages <= 0) return null
                ImportedSource(
                    filename = file.name,
                    fileType = "pdf",
                    pageCount = pages,
                    content = extractPdfText(path),
                    pdfPath = file.absolutePath
                )
            }
            else -> null
        }
    }
}

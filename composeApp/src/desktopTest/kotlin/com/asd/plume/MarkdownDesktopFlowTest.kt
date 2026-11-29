package com.asd.plume

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.asd.plume.data.createDesktopAppContainer
import com.asd.plume.domain.Note
import com.asd.plume.image.DesktopImageStore
import com.asd.plume.image.ImageImportResult
import com.asd.plume.image.MarkdownImageService
import com.asd.plume.image.MarkdownImages
import com.asd.plume.markdown.MarkdownEditing
import com.asd.plume.ui.note.NoteEditorScreen
import com.asd.plume.ui.note.PreviewBody
import com.asd.plume.ui.theme.PlumeTheme
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.EncodedImageFormat
import java.awt.Color
import java.awt.Font
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 桌面端全链路验证（无人工点击，等价于「新建笔记 → 输入 Markdown → 插入 png → 预览 → 重启」）：
 *
 * 1. 用真实 SQLDelight 文件库新建一条笔记；
 * 2. 通过 [MarkdownImageService] 把 png 复制进图片目录，并用 [MarkdownEditing] 生成正文；
 * 3. 换一个容器实例 / ImageStore 实例模拟重启，按 `image://<id>` 读回同一份字节；
 * 4. 用 Compose 离屏渲染（与桌面窗口同一套渲染器）把「预览」和「编辑」页画成 png，
 *    作为 `docs/screenshots/` 的证据。
 *
 * 之所以离屏渲染：本机当前会话无法向桌面注入鼠标键盘（SendInput 返回 ERROR_ACCESS_DENIED），
 * 但渲染与持久化走的是与真实窗口完全相同的代码路径。
 */
class MarkdownDesktopFlowTest {

    private lateinit var root: File
    private lateinit var dbFile: File
    private lateinit var imagesDir: File
    private lateinit var screenshots: File

    @BeforeTest
    fun setUp() {
        root = Files.createTempDirectory("plume-markdown-flow").toFile()
        dbFile = File(root, "plume.db")
        imagesDir = File(root, "images").also { it.mkdirs() }
        screenshots = File(System.getProperty("user.dir"), "build/screenshots").also { it.mkdirs() }
    }

    @AfterTest
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun markdownNoteWithImageSurvivesRestartAndRenders() = runTest {
        val png = samplePng()

        // ---- 1. 新建笔记：把图片复制进数据目录，引用写进正文 ----
        val container = createDesktopAppContainer(dbFile)
        val store = DesktopImageStore(imagesDir)
        val service = MarkdownImageService(store)
        val imported = assertIs<ImageImportResult.Imported>(
            service.import("plume-test-image.png", png, alt = "插入图片演示")
        )
        val intro = "## 端侧 Markdown\n\n**加粗**、*斜体*、`行内代码`、[链接](https://example.com)\n\n- [x] 编辑与预览\n- [ ] 图片管理\n\n| 能力 | 状态 |\n| --- | --- |\n| 插入图片 | 已支持 |"
        val written = MarkdownEditing.insertBlock(
            text = intro,
            selectionStart = intro.length,
            selectionEnd = intro.length,
            snippet = imported.markdown
        )
        val note = Note(
            id = "markdown-flow",
            title = "Markdown 编辑演示",
            content = written.text,
            updatedAt = 1_800_000_200_000L,
            tags = listOf("markdown", "图片")
        )
        container.noteRepository.upsert(note)

        // ---- 2. 重启：新容器 + 新 ImageStore，仍能按引用读回 ----
        val reopened = createDesktopAppContainer(dbFile)
        val loadedNote = assertNotNull(reopened.noteRepository.get("markdown-flow"))
        val refs = MarkdownImages.referencesIn(loadedNote.content)
        assertEquals(listOf(imported.id), refs.map { it.id })
        assertEquals("插入图片演示", refs.single().alt)
        val reloadedBytes = assertNotNull(DesktopImageStore(imagesDir).load(imported.id))
        assertContentEquals(png, reloadedBytes)

        // ---- 3. 预览页渲染（重启后的容器 + 新 store） ----
        val previewFile = File(screenshots, "desktop-markdown-preview.png")
        renderScene(previewFile) {
            PreviewBody(
                innerPadding = PaddingValues(0.dp),
                title = loadedNote.title,
                tags = loadedNote.tags,
                body = loadedNote.content,
                imageStore = DesktopImageStore(imagesDir)
            )
        }
        assertTrue(previewFile.length() > 10_000, "预览截图应包含图片，实际 ${previewFile.length()} 字节")
        assertTrue(colorVariety(previewFile) > 24, "预览截图不应是纯色（图片/文字应被画出来）")

        // ---- 4. 编辑页渲染（真实 NoteEditorScreen：编辑/预览切换 + 插入图片入口） ----
        val editorFile = File(screenshots, "desktop-markdown-editor.png")
        renderScene(editorFile) {
            NoteEditorScreen(
                repository = reopened.noteRepository,
                noteId = "markdown-flow",
                onDone = {}
            )
        }
        assertTrue(editorFile.length() > 10_000, "编辑页截图应有内容")

        println("markdown screenshots -> ${previewFile.absolutePath}, ${editorFile.absolutePath}")
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun renderScene(out: File, content: @Composable () -> Unit) {
        val scene = ImageComposeScene(width = 480, height = 820, density = Density(1f)) {
            PlumeTheme {
                Surface(color = MaterialTheme.colorScheme.background) { content() }
            }
        }
        try {
            // LaunchedEffect 里的数据加载/图片解码需要几帧才能落到画面上
            repeat(6) { frame ->
                scene.render(frame * 16_000_000L)
                Thread.sleep(120)
            }
            val image = scene.render(7 * 16_000_000L)
            val data = image.encodeToData(EncodedImageFormat.PNG) ?: error("PNG 编码失败")
            out.writeBytes(data.bytes)
        } finally {
            scene.close()
        }
    }

    private fun colorVariety(file: File): Int {
        val image = ImageIO.read(file)
        val colors = mutableSetOf<Int>()
        var y = 0
        while (y < image.height) {
            var x = 0
            while (x < image.width) {
                colors += image.getRGB(x, y)
                x += 7
            }
            y += 7
        }
        return colors.size
    }

    /** 生成一张有辨识度的 png：渐变底 + 白框 + 文字。 */
    private fun samplePng(): ByteArray {
        val image = BufferedImage(640, 400, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        try {
            g.color = Color(28, 86, 150)
            g.fillRect(0, 0, 640, 400)
            g.color = Color(120, 200, 255)
            g.drawRect(20, 20, 600, 360)
            g.color = Color(240, 246, 252)
            g.font = Font(Font.SANS_SERIF, Font.BOLD, 34)
            g.drawString("Plume Markdown", 46, 190)
            g.font = Font(Font.SANS_SERIF, Font.PLAIN, 20)
            g.drawString("insert image / local store / survives restart", 46, 232)
        } finally {
            g.dispose()
        }
        val bytes = java.io.ByteArrayOutputStream()
        ImageIO.write(image, "png", bytes)
        return bytes.toByteArray()
    }
}

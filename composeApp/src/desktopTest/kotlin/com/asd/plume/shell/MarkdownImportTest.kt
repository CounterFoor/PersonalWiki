package com.asd.plume.shell

import com.asd.plume.navigation.DraftRequests
import com.asd.plume.navigation.NoteDraft
import com.asd.plume.navigation.Notices
import java.io.File
import java.nio.charset.Charset
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * `.md` 导入（D19/D20）：只读原文件、UTF-8 优先、超限拒绝、按规范化路径去重。
 */
class MarkdownImportTest {

    private lateinit var dir: File

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("plume-md").toFile()
        DraftRequests.consume()
        Notices.consume()
    }

    @AfterTest
    fun tearDown() {
        DraftRequests.consume()
        Notices.consume()
        dir.deleteRecursively()
    }

    @Test
    fun `loads utf-8 markdown as an unsaved draft`() {
        val file = File(dir, "周报.md").apply { writeText("# 周报\n\n完成 t3。\n") }

        val result = MarkdownImport.load(file)

        assertIs<MarkdownImport.Result.Loaded>(result)
        assertEquals("周报", result.draft.title)
        assertEquals("# 周报\n\n完成 t3。\n", result.draft.body)
        assertEquals(file.absolutePath, result.draft.sourcePath)
    }

    @Test
    fun `utf-8 bom is stripped and utf-16 bom is honoured`() {
        val utf8 = File(dir, "bom8.md").apply {
            writeBytes(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "你好".toByteArray())
        }
        val utf16 = File(dir, "bom16.md").apply {
            writeBytes(
                byteArrayOf(0xFF.toByte(), 0xFE.toByte()) +
                    "你好".toByteArray(Charsets.UTF_16LE)
            )
        }

        assertEquals("你好", (MarkdownImport.load(utf8) as MarkdownImport.Result.Loaded).draft.body)
        assertEquals("你好", (MarkdownImport.load(utf16) as MarkdownImport.Result.Loaded).draft.body)
    }

    @Test
    fun `falls back to the system charset when utf-8 is invalid`() {
        // 用系统默认字符集写一段“非 UTF-8 合法”的字节：在中文 Windows 上就是 GBK。
        val system = Charset.defaultCharset()
        if (system == Charsets.UTF_8) return // 系统就是 UTF-8 时这个回退没有可验证路径
        val file = File(dir, "gbk.md")
        file.writeBytes("中文备注".toByteArray(system))

        val loaded = MarkdownImport.load(file) as MarkdownImport.Result.Loaded
        assertEquals("中文备注", loaded.draft.body)
    }

    @Test
    fun `rejects files over the size limit with a readable reason`() {
        val file = File(dir, "huge.md")
        file.writeBytes(ByteArray((MarkdownImport.MAX_BYTES + 1).toInt()) { 'a'.code.toByte() })

        val rejected = MarkdownImport.load(file) as MarkdownImport.Result.Rejected
        assertTrue(rejected.reason.contains("8 MB"), rejected.reason)
        assertTrue(rejected.reason.contains("huge.md"), rejected.reason)
    }

    @Test
    fun `rejects missing files and other extensions`() {
        assertTrue((MarkdownImport.load(File(dir, "nope.md")) as MarkdownImport.Result.Rejected).reason.contains("找不到"))
        val txt = File(dir, "note.txt").apply { writeText("x") }
        assertTrue((MarkdownImport.load(txt) as MarkdownImport.Result.Rejected).reason.contains("只支持"))
    }

    @Test
    fun `loadAll keeps the first eight files and reports the rest`() {
        val files = (1..11).map { File(dir, "n$it.md").apply { writeText("$it") } }
        val batch = MarkdownImport.loadAll(files.map { it.absolutePath })

        assertEquals(MarkdownImport.MAX_FILES, batch.drafts.size)
        assertEquals(listOf("1", "2", "3", "4", "5", "6", "7", "8"), batch.drafts.map { it.body })
        assertEquals(3, batch.ignored, "超出 8 个的部分应被计入 ignored（只取前 8 个）")
    }

    @Test
    fun `loadAll reports unreadable files in the batch instead of failing the whole open`() {
        val ok = File(dir, "ok.md").apply { writeText("ok") }
        val batch = MarkdownImport.loadAll(listOf("C:/notes/不存在.md", ok.absolutePath))

        assertEquals(1, batch.drafts.size)
        assertTrue(batch.problems.single().contains("找不到"), batch.problems.toString())
    }

    @Test
    fun `importer deduplicates the same file by canonical path`() {
        val file = File(dir, "a.md").apply { writeText("x") }
        val importer = DraftImporter()

        val first = importer.import(listOf(file.absolutePath))
        val second = importer.import(listOf(file.absolutePath))
        val third = importer.import(listOf(File(dir, "./a.md").absolutePath))

        assertEquals(1, first.drafts.size)
        assertTrue(second.drafts.isEmpty())
        assertEquals(listOf(file.absolutePath), second.duplicates)
        assertTrue(third.drafts.isEmpty(), "规范化路径相同也算重复")
    }

    @Test
    fun `draft requests carry drafts to the ui exactly once`() {
        val draft = NoteDraft(title = "t", body = "b", sourcePath = "C:/a.md")
        DraftRequests.deliver(listOf(draft))

        // replay=1：App 尚未开始收集时也能拿到；消费之后缓存清空，不会重复打开编辑器。
        assertEquals(listOf(draft), DraftRequests.requests.replayCache.last())
        DraftRequests.consume()
        assertTrue(DraftRequests.requests.replayCache.isEmpty())
    }

    @Test
    fun `empty delivery is ignored so a stale replay cannot open a blank editor`() {
        DraftRequests.deliver(emptyList())
        assertTrue(DraftRequests.requests.replayCache.isEmpty())
    }

    // ---- t8：GBK / 缺字符集 / 坏字节 / 8 MB 边界 / 失败必须可见 ----

    @Test
    fun `gbk markdown decodes when the fallback charset is available`() {
        val gbk = Charset.forName("GBK")
        val bytes = "中文备注：GBK 文件".toByteArray(gbk)

        val decoded = MarkdownImport.decodeDetailed(bytes, fallbackCharsetName = "GBK")

        assertIs<MarkdownImport.Decoded.Text>(decoded)
        assertEquals("中文备注：GBK 文件", decoded.value)
    }

    @Test
    fun `gbk markdown decodes through native encoding when no fallback is injected`() {
        // 复现便携版运行时的真实条件：file.encoding=UTF-8（JEP 400），系统 ANSI 代码页是 GBK。
        val key = "native.encoding"
        val previous = System.getProperty(key)
        System.setProperty(key, "GBK")
        try {
            val bytes = "中文备注：系统代码页".toByteArray(Charset.forName("GBK"))

            val decoded = MarkdownImport.decodeDetailed(bytes)

            assertIs<MarkdownImport.Decoded.Text>(decoded)
            assertEquals("中文备注：系统代码页", decoded.value)
        } finally {
            if (previous == null) System.clearProperty(key) else System.setProperty(key, previous)
        }
    }

    @Test
    fun `missing charset is reported instead of silently failing`() {
        val bytes = "中文".toByteArray(Charset.forName("GBK"))

        val decoded = MarkdownImport.decodeDetailed(bytes, fallbackCharsetName = "X-NOT-A-CHARSET")

        assertIs<MarkdownImport.Decoded.Failed>(decoded)
        assertTrue(decoded.reason.contains("X-NOT-A-CHARSET"), decoded.reason)
        assertTrue(decoded.reason.contains("jdk.charsets"), decoded.reason)
    }

    @Test
    fun `malformed bytes report the fallback charset in the reason`() {
        // 0x80/0x81 在 US-ASCII 里是非法字节，UTF-8 也解不出来。
        val decoded = MarkdownImport.decodeDetailed(
            byteArrayOf(0x80.toByte(), 0x81.toByte(), 0x41),
            fallbackCharsetName = "US-ASCII",
        )

        assertIs<MarkdownImport.Decoded.Failed>(decoded)
        assertTrue(decoded.reason.contains("US-ASCII"), decoded.reason)
        assertTrue(decoded.reason.contains("UTF-8"), decoded.reason)
    }

    @Test
    fun `truncated utf-16 reports the bom instead of a generic failure`() {
        val decoded = MarkdownImport.decodeDetailed(
            byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x41)
        )

        assertIs<MarkdownImport.Decoded.Failed>(decoded)
        assertTrue(decoded.reason.contains("UTF-16LE"), decoded.reason)
    }

    @Test
    fun `eight megabyte boundary is accepted and one byte more is rejected`() {
        val exact = File(dir, "exact.md")
        exact.writeBytes(ByteArray(MarkdownImport.MAX_BYTES.toInt()) { 'a'.code.toByte() })
        val loaded = MarkdownImport.load(exact) as MarkdownImport.Result.Loaded
        assertEquals(MarkdownImport.MAX_BYTES.toInt(), loaded.draft.body.length)

        val over = File(dir, "over.md")
        over.writeBytes(ByteArray(MarkdownImport.MAX_BYTES.toInt() + 1) { 'a'.code.toByte() })
        val rejected = MarkdownImport.load(over) as MarkdownImport.Result.Rejected
        assertTrue(rejected.reason.contains("8 MB"), rejected.reason)
    }

    @Test
    fun `importer surfaces every problem through notices`() {
        val importer = DraftImporter()

        val batch = importer.import(
            listOf(
                File(dir, "缺失.md").absolutePath,
                File(dir, "笔记.txt").apply { writeText("x") }.absolutePath,
            )
        )

        assertEquals(2, batch.problems.size)
        val notice = Notices.messages.replayCache.last()
        assertTrue(notice.contains("找不到"), notice)
        assertTrue(notice.contains("只支持"), notice)
    }
}

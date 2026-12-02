package com.asd.plume.shell

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 拖拽过滤（design D27）：只接受真实存在的 Markdown 文件。
 *
 * 目录、不存在的路径、其它扩展名都要被丢掉——导入解析属于打开通道，不在这里做。
 */
class DropFilesTest {

    @Test
    fun acceptsMarkdownExtensionsCaseInsensitively() {
        val dir = Files.createTempDirectory("drop-test").toFile()
        try {
            val md = File(dir, "note.MD").apply { writeText("# hi") }
            val markdown = File(dir, "readme.markdown").apply { writeText("x") }
            val mkd = File(dir, "old.mkd").apply { writeText("x") }
            val accepted = DropFiles.markdownOnly(listOf(md.absolutePath, markdown.absolutePath, mkd.absolutePath))
            assertEquals(listOf(md.absolutePath, markdown.absolutePath, mkd.absolutePath), accepted)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun rejectsDirectoriesMissingFilesAndOtherExtensions() {
        val dir = Files.createTempDirectory("drop-test").toFile()
        try {
            val txt = File(dir, "note.txt").apply { writeText("x") }
            val missing = File(dir, "ghost.md")
            val paths = listOf(dir.absolutePath, txt.absolutePath, missing.absolutePath)
            assertTrue(DropFiles.markdownOnly(paths).isEmpty())
            assertEquals(3, DropFiles.rejectedCount(paths))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun deduplicatesAndTrimsPaths() {
        val dir = Files.createTempDirectory("drop-test").toFile()
        try {
            val md = File(dir, "a.md").apply { writeText("x") }
            val accepted = DropFiles.markdownOnly(
                listOf("  ${md.absolutePath}  ", md.absolutePath, "", "   ")
            )
            assertEquals(listOf(md.absolutePath), accepted)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun rejectedCountIgnoresBlanksAndDuplicates() {
        val dir = Files.createTempDirectory("drop-test").toFile()
        try {
            val txt = File(dir, "b.txt").apply { writeText("x") }
            assertEquals(
                1,
                DropFiles.rejectedCount(listOf(txt.absolutePath, " ", txt.absolutePath, ""))
            )
            assertEquals(0, DropFiles.rejectedCount(listOf("", "   ")))
        } finally {
            dir.deleteRecursively()
        }
    }
}

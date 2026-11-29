package com.asd.plume.image

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 图片引用解析、id 校验与落盘路径拼装。 */
class MarkdownImagesTest {

    @Test
    fun parsesStrictLineReference() {
        val ref = MarkdownImages.parseReference("  ![截图](image://1730000000000-shot.png)  ")

        assertEquals("1730000000000-shot.png", ref?.id)
        assertEquals("截图", ref?.alt)
    }

    @Test
    fun doesNotTreatInlineReferenceAsWholeLine() {
        assertNull(MarkdownImages.parseReference("前面 ![图](image://a.png)"))
        assertNull(MarkdownImages.parseReference("![图](https://example.com/a.png)"))
    }

    @Test
    fun validatesImageIds() {
        assertTrue(MarkdownImages.isValidId("1730000000000-shot_1.png"))
        assertFalse(MarkdownImages.isValidId(""))
        assertFalse(MarkdownImages.isValidId("../a.png"))
        assertFalse(MarkdownImages.isValidId("dir/a.png"))
        assertFalse(MarkdownImages.isValidId("dir\\a.png"))
        assertFalse(MarkdownImages.isValidId("a..b.png"))
    }

    @Test
    fun formatsAndRoundTripsReference() {
        val markdown = MarkdownImages.format("173-a.png", "架构]图")

        assertEquals("![架构图](image://173-a.png)", markdown)
        assertEquals("173-a.png", MarkdownImages.parseReference(markdown)?.id)
    }

    @Test
    fun formatRejectsInvalidId() {
        assertFailsWith<IllegalArgumentException> { MarkdownImages.format("../a.png", "x") }
    }

    @Test
    fun findsReferencesInBody() {
        val body = """
            第一段 ![a](image://1-a.png)
            ![b](image://2-b.png)
            又是 ![c](image://1-a.png)
        """.trimIndent()

        assertEquals(listOf("1-a.png", "2-b.png"), MarkdownImages.idsIn(body))
        assertEquals(3, MarkdownImages.referencesIn(body).size)
    }

    @Test
    fun sanitizesFileNames() {
        assertEquals("shot-1.png", MarkdownImages.sanitizeFileName("shot 1.png"))
        assertEquals("image.png", MarkdownImages.sanitizeFileName("我的 图片.PNG"))
        assertEquals("notes.png", MarkdownImages.sanitizeFileName("notes.txt"))
        assertEquals("image.png", MarkdownImages.sanitizeFileName(""))
        assertEquals("pic.jpg", MarkdownImages.sanitizeFileName("C:\\Users\\me\\pic.jpg"))
        assertEquals("pic.jpg", MarkdownImages.sanitizeFileName("dir/pic.jpg"))
    }

    @Test
    fun newIdIsDeterministic() {
        assertEquals("1000-shot-1.png", MarkdownImages.newId(1000L, "shot 1.png"))
    }

    @Test
    fun nextAvailableIdAppendsCounter() {
        val taken = setOf("1000-a.png", "1000-a-2.png")

        assertEquals("1000-a.png", MarkdownImages.nextAvailableId("1000-a.png") { it in setOf("x") })
        assertEquals("1000-a-3.png", MarkdownImages.nextAvailableId("1000-a.png") { it in taken })
    }

    @Test
    fun resolvesPathUnderBaseDirectory() {
        assertEquals(
            "C:/Users/me/.plume/images/1-a.png",
            MarkdownImages.resolvePath("C:\\Users\\me\\.plume\\images", "1-a.png")
        )
        assertEquals("/data/app/files/images/1-a.png", MarkdownImages.resolvePath("/data/app/files/images/", "1-a.png"))
        assertFailsWith<IllegalArgumentException> { MarkdownImages.resolvePath("~/.plume/images", "../1-a.png") }
    }

    @Test
    fun recognizesSupportedImageExtensions() {
        assertTrue(MarkdownImages.isSupportedImage("a.PNG"))
        assertTrue(MarkdownImages.isSupportedImage("a.jpeg"))
        assertFalse(MarkdownImages.isSupportedImage("a.txt"))
        assertFalse(MarkdownImages.isSupportedImage("a"))
    }
}

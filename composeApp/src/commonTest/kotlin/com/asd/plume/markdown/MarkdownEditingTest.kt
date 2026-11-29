package com.asd.plume.markdown

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 插入图片时的文本编辑：引用必须独占一行，光标停在片段末尾。 */
class MarkdownEditingTest {

    private val snippet = "![图](image://1-a.png)"

    @Test
    fun insertsIntoEmptyDocument() {
        val edit = MarkdownEditing.insertBlock("", 0, 0, snippet)

        assertEquals("$snippet\n", edit.text)
        assertEquals(snippet.length, edit.cursor)
    }

    @Test
    fun insertsAfterParagraphWithBlankLine() {
        val edit = MarkdownEditing.insertBlock("第一段", 3, 3, snippet)

        assertEquals("第一段\n\n$snippet\n", edit.text)
        assertEquals(3 + 2 + snippet.length, edit.cursor)
    }

    @Test
    fun insertsWhenTextAlreadyEndsWithSingleNewline() {
        val edit = MarkdownEditing.insertBlock("第一段\n", 4, 4, snippet)

        assertEquals("第一段\n\n$snippet\n", edit.text)
    }

    @Test
    fun insertsInMiddleOfText() {
        val edit = MarkdownEditing.insertBlock("abcdef", 3, 3, snippet)

        assertEquals("abc\n\n$snippet\n\ndef", edit.text)
        assertEquals(3 + 2 + snippet.length, edit.cursor)
    }

    @Test
    fun replacesSelectedText() {
        val edit = MarkdownEditing.insertBlock("abcdef", 2, 4, snippet)

        assertEquals("ab\n\n$snippet\n\nef", edit.text)
    }

    @Test
    fun coercesOutOfRangeSelection() {
        val edit = MarkdownEditing.insertBlock("abc", 99, 99, snippet)

        assertEquals("abc\n\n$snippet\n", edit.text)
    }

    @Test
    fun rejectsBlankSnippet() {
        assertFailsWith<IllegalArgumentException> {
            MarkdownEditing.insertBlock("abc", 0, 0, "   ")
        }
    }
}

package com.asd.plume.markdown

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 打字手感（回车续列表、括号配对）与格式化的纯逻辑。
 *
 * 这些函数是「像 Typora 一样写 Markdown」的全部规则；UI 只负责把返回值写回输入框，
 * 所以行为可以在这里逐条钉住，不需要跑 Compose。
 */
class MarkdownTypingTest {

    // 键入一个字符：文本 + 光标，模拟输入法已提交的状态
    private fun type(old: String, cursor: Int, ch: Char) = old.substring(0, cursor) + ch + old.substring(cursor)

    private fun after(old: String, new: String, cursor: Int) =
        MarkdownTyping.afterChange(old, new, cursor, composing = false)

    // ---------- 回车续写 ----------

    @Test
    fun enterContinuesBulletList() {
        val old = "- 第一条"
        val typed = type(old, old.length, '\n')
        val edit = after(old, typed, typed.length)
        assertNotNull(edit)
        assertEquals("- 第一条\n- ", edit.text)
        assertEquals("- 第一条\n- ".length, edit.cursor)
    }

    @Test
    fun enterContinuesOrderedListWithNextNumber() {
        val old = "3. 第三条"
        val typed = type(old, old.length, '\n')
        val edit = after(old, typed, typed.length)
        assertNotNull(edit)
        assertEquals("3. 第三条\n4. ", edit.text)
    }

    @Test
    fun enterKeepsIndentAndTaskBox() {
        val old = "  - [x] 已完成"
        val typed = type(old, old.length, '\n')
        val edit = after(old, typed, typed.length)
        assertNotNull(edit)
        assertEquals("  - [x] 已完成\n  - [ ] ", edit.text, "新任务应从「未完成」开始")
    }

    @Test
    fun enterOnEmptyListItemEndsTheList() {
        val old = "- 唯一一条\n- "
        val typed = type(old, old.length, '\n')
        val edit = after(old, typed, typed.length)
        assertNotNull(edit)
        // 清掉空项：列表结束，光标落在列表下方的新空行上，接着敲字就是普通段落
        assertEquals("- 唯一一条\n", edit.text)
        assertEquals("- 唯一一条\n".length, edit.cursor)
    }

    @Test
    fun enterContinuesQuote() {
        val old = "> 引用"
        val typed = type(old, old.length, '\n')
        val edit = after(old, typed, typed.length)
        assertNotNull(edit)
        assertEquals("> 引用\n> ", edit.text)
    }

    @Test
    fun enterOnEmptyQuoteLeavesBlankLineToTypeInto() {
        val old = "> 引用\n> "
        val typed = type(old, old.length, '\n')
        val edit = after(old, typed, typed.length)
        assertNotNull(edit)
        // 引用结束，光标落在引用下方的空行：继续敲字就是普通段落
        assertEquals("> 引用\n", edit.text)
        assertEquals("> 引用\n".length, edit.cursor)
    }

    @Test
    fun enterInsideCodeFenceIsNotRewritten() {
        val old = "```\n- not a list"
        val typed = type(old, old.length, '\n')
        assertNull(after(old, typed, typed.length), "代码块里的回车必须原样插入")
    }

    @Test
    fun plainParagraphEnterIsNotRewritten() {
        val old = "普通一段话"
        val typed = type(old, old.length, '\n')
        assertNull(after(old, typed, typed.length))
    }

    // ---------- 配对与跳过 ----------

    @Test
    fun typingOpenParenPairsIt() {
        val old = "见"
        val typed = type(old, 1, '(')
        val edit = after(old, typed, 2)
        assertNotNull(edit)
        assertEquals("见()", edit.text)
        assertEquals(2, edit.cursor)
    }

    @Test
    fun typingCloserSkipsOverExistingOne() {
        val old = "见()"
        val typed = type(old, 2, ')')
        val edit = after(old, typed, 3)
        assertNotNull(edit)
        assertEquals("见()", edit.text)
        assertEquals(3, edit.cursor)
    }

    @Test
    fun backtickDoesNotPairWhenTypingFence() {
        val old = "``"
        val typed = type(old, 2, '`')
        assertNull(after(old, typed, 3), "第三个反引号要保持原样，方便敲代码围栏")
    }

    @Test
    fun bracketBeforeWordIsNotPaired() {
        val old = "abc"
        val typed = type(old, 0, '[')
        assertNull(after(old, typed, 1), "在已有文字前加 [ 多半是包住已有的词，不该自动补 ]")
    }

    @Test
    fun composingTextIsNeverRewritten() {
        val old = "见"
        val typed = type(old, 1, '(')
        assertNull(
            MarkdownTyping.afterChange(old, typed, 2, composing = true),
            "输入法组词中不能改文本，否则组词会断"
        )
    }

    @Test
    fun multiCharacterChangeIsIgnored() {
        assertNull(MarkdownTyping.afterChange("ab", "abcd", 4, composing = false), "粘贴 / 撤销一次变多个字符，不做处理")
    }

    @Test
    fun caretNotAfterInsertedCharIsIgnored() {
        // 文本多了 1 个字符，但光标不在末尾（输入法选区替换）：不能按「光标前一个字符」猜
        assertNull(
            MarkdownTyping.afterChange("- x", "- x\n", 1, composing = false),
            "光标不在新字符之后时不续写列表"
        )
    }

    // ---------- 行内格式化 ----------

    @Test
    fun boldWrapsSelection() {
        val edit = MarkdownTyping.toggleWrap("加粗这段", 0, 4, "**")
        assertEquals("**加粗这段**", edit.text)
        assertEquals(2, edit.selStart)
        assertEquals(6, edit.selEnd)
    }

    @Test
    fun boldUnwrapsWhenAlreadyMarked() {
        val edit = MarkdownTyping.toggleWrap("**加粗**", 2, 4, "**")
        assertEquals("加粗", edit.text)
        assertEquals(0, edit.selStart)
        assertEquals(2, edit.selEnd)
    }

    @Test
    fun italicDoesNotStealBoldMarkers() {
        // 选区内文本是 **粗体**，点斜体应包在外面而不是拆掉粗体
        val edit = MarkdownTyping.toggleWrap("**粗体**", 0, 6, "*")
        assertEquals("*" + "**粗体**" + "*", edit.text)
    }

    @Test
    fun emptySelectionInsertsPairAndPlacesCursorInside() {
        val edit = MarkdownTyping.toggleWrap("ab", 1, 1, "**")
        assertEquals("a****b", edit.text)
        assertEquals(3, edit.selStart)
    }

    // ---------- 标题 ----------

    @Test
    fun headingSetsAndTogglesLevel() {
        assertEquals("# 标题", MarkdownTyping.setHeading("标题", 1, 1).text)
        assertEquals("## 标题", MarkdownTyping.setHeading("# 标题", 3, 2).text, "改级应替换而不是叠加")
        assertEquals("标题", MarkdownTyping.setHeading("## 标题", 4, 2).text, "同一级再点一次取消")
        assertEquals("标题", MarkdownTyping.setHeading("# 标题", 2, 0).text)
    }

    // ---------- 行前缀 ----------

    @Test
    fun bulletTogglesAllLines() {
        val added = MarkdownTyping.toggleLinePrefix("一\n二", 0, 3, LinePrefix.Bullet)
        assertEquals("- 一\n- 二", added.text)
        val removed = MarkdownTyping.toggleLinePrefix(added.text, 0, added.text.length, LinePrefix.Bullet)
        assertEquals("一\n二", removed.text)
    }

    @Test
    fun taskDoesNotCountAsPlainBullet() {
        val once = MarkdownTyping.toggleLinePrefix("待办", 0, 2, LinePrefix.Task)
        assertEquals("- [ ] 待办", once.text)
        // 已经是待办：再点「无序列表」应替换成普通列表，而不是因为「都以 - 开头」被当成已加过而移除
        val replaced = MarkdownTyping.toggleLinePrefix(once.text, 0, once.text.length, LinePrefix.Bullet)
        assertEquals("- 待办", replaced.text)
    }

    @Test
    fun numberedRestartsFromOne() {
        val edit = MarkdownTyping.toggleLinePrefix("甲\n乙\n丙", 0, 5, LinePrefix.Numbered)
        assertEquals("1. 甲\n2. 乙\n3. 丙", edit.text)
    }

    @Test
    fun quoteKeepsBlankLines() {
        val edit = MarkdownTyping.toggleLinePrefix("一\n\n二", 0, 4, LinePrefix.Quote)
        assertEquals("> 一\n\n> 二", edit.text, "空行不加前缀，避免把段落合并成一块引用")
    }

    // ---------- 链接 ----------

    @Test
    fun linkUsesSelectionAsLabel() {
        val edit = MarkdownTyping.insertLink("见文档", 1, 3)
        assertEquals("见[文档]()", edit.text)
        // 光标落在括号里 `(` 与 `)` 之间，方便直接输入 URL
        assertEquals("见[文档](".length, edit.selStart)
    }

    @Test
    fun emptyLinkPutsCursorInLabel() {
        val edit = MarkdownTyping.insertLink("ab", 2, 2)
        assertEquals("ab[]()", edit.text)
        assertEquals(3, edit.selStart)
    }

    @Test
    fun formatEnumDispatches() {
        assertTrue(MarkdownFormat.Bold.apply("x", 0, 1).text == "**x**")
        assertEquals("1. x", MarkdownFormat.Numbered.apply("x", 0, 1).text)
    }
}

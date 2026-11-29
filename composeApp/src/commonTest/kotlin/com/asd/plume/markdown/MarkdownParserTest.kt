package com.asd.plume.markdown

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Markdown 解析：图片语法、任务列表、表格与行内样式。
 * 这些用例直接锁住「编辑页写进去的东西预览能认出来」。
 */
class MarkdownParserTest {

    @Test
    fun parsesStandaloneImageReference() {
        val blocks = parseBlocks("![截图](image://1730000000000-shot.png)")

        val image = assertIs<MdBlock.Image>(blocks.single())
        assertEquals("1730000000000-shot.png", image.id)
        assertEquals("截图", image.alt)
    }

    @Test
    fun parsesImageReferenceWithEmptyAlt() {
        val image = assertIs<MdBlock.Image>(parseBlocks("![](image://a.png)").single())
        assertEquals("a.png", image.id)
        assertEquals("", image.alt)
    }

    @Test
    fun rejectsInvalidImageIdAsImageBlock() {
        // 路径穿越 / 带目录的 id 不允许被当成图片块，只能落到普通段落
        val blocks = parseBlocks("![x](image://../secret.png)")
        assertEquals(1, blocks.size)
        assertIs<MdBlock.Paragraph>(blocks.single())
    }

    @Test
    fun keepsInlineImageInsideParagraphAndDegradesToText() {
        val paragraph = assertIs<MdBlock.Paragraph>(parseBlocks("看这张 ![图](image://a.png) 就行").single())
        val spans = parseInline(paragraph.text)
        assertTrue(spans.any { it is MdInline.InlineImage && it.id == "a.png" })
    }

    @Test
    fun parsesTaskListGlyphs() {
        val blocks = parseBlocks("- [ ] 未完成\n- [x] 已完成")
        val bullets = blocks.filterIsInstance<MdBlock.Bullet>()
        assertEquals(2, bullets.size)
        assertEquals("☐", bullets[0].glyph)
        assertEquals("未完成", bullets[0].text)
        assertEquals("☑", bullets[1].glyph)
        assertEquals("已完成", bullets[1].text)
    }

    @Test
    fun orderedListKeepsNumberOnlyInGlyph() {
        // 回归：正文若保留 "1."，渲染层会拼成「1. 1. first」
        val bullets = parseBlocks("1. first\n2. second").filterIsInstance<MdBlock.Bullet>()

        assertEquals(2, bullets.size)
        assertEquals("1.", bullets[0].glyph)
        assertEquals("first", bullets[0].text)
        assertEquals("2.", bullets[1].glyph)
        assertEquals("second", bullets[1].text)
    }

    @Test
    fun orderedListAcceptsParenthesisMarker() {
        val bullet = assertIs<MdBlock.Bullet>(parseBlocks("3) third").single())

        assertEquals("3)", bullet.glyph)
        assertEquals("third", bullet.text)
    }

    @Test
    fun unorderedListKeepsTextUnchanged() {
        val bullets = parseBlocks("- 原样 保留\n* 星号 列表").filterIsInstance<MdBlock.Bullet>()

        assertEquals("原样 保留", bullets[0].text)
        assertEquals(null, bullets[0].glyph)
        assertEquals("星号 列表", bullets[1].text)
        assertEquals(null, bullets[1].glyph)
    }

    @Test
    fun indentedNestedItemsStillParseAsFlatBullets() {
        // 缩进列表本来就按扁平项渲染，这里锁住修复前后行为一致
        val bullets = parseBlocks("- 一级\n  - 二级\n    1. 三级").filterIsInstance<MdBlock.Bullet>()

        assertEquals(3, bullets.size)
        assertEquals("一级", bullets[0].text)
        assertEquals("二级", bullets[1].text)
        assertEquals("1.", bullets[2].glyph)
        assertEquals("三级", bullets[2].text)
    }

    @Test
    fun decimalNumbersAreNotTreatedAsOrderedList() {
        assertEquals("3.14 是圆周率", assertIs<MdBlock.Paragraph>(parseBlocks("3.14 是圆周率").single()).text)
    }

    @Test
    fun parsesTableAndDropsSeparatorRow() {
        val table = assertIs<MdBlock.Table>(
            parseBlocks("| 概念 | 说明 |\n| --- | --- |\n| KV cache | 缓存 |").single()
        )
        assertEquals(2, table.rows.size)
        assertEquals(listOf("概念", "说明"), table.rows[0])
        assertEquals(listOf("KV cache", "缓存"), table.rows[1])
    }

    @Test
    fun parsesHeadingQuoteAndCodeBlock() {
        val blocks = parseBlocks("## 标题\n> 引用一行\n```kotlin\nval a = 1\n```")
        assertEquals("标题", assertIs<MdBlock.Heading>(blocks[0]).text)
        assertEquals("引用一行", assertIs<MdBlock.Quote>(blocks[1]).text)
        val code = assertIs<MdBlock.Code>(blocks[2])
        assertEquals("kotlin", code.language)
        assertEquals("val a = 1", code.text)
    }

    @Test
    fun parsesInlineBoldItalicCodeAndLink() {
        val spans = parseInline("**粗体**、*斜体*、`code`、[链接](https://example.com)")

        assertTrue(spans.contains(MdInline.Bold("粗体")))
        assertTrue(spans.contains(MdInline.Italic("斜体")))
        assertTrue(spans.contains(MdInline.Code("code")))
        assertTrue(spans.contains(MdInline.Link("链接", "https://example.com")))
    }

    @Test
    fun parsesUnderscoreItalicAndLeavesPlainText() {
        val spans = parseInline("前 _斜_ 后")
        assertEquals(MdInline.Plain("前 "), spans[0])
        assertEquals(MdInline.Italic("斜"), spans[1])
        assertEquals(MdInline.Plain(" 后"), spans[2])
    }

    @Test
    fun citationMarkersBecomeReadableText() {
        val paragraph = assertNotNull(parseBlocks("结论见 [^1]").firstOrNull())
        assertIs<MdBlock.Paragraph>(paragraph)
        assertEquals("结论见 [1]", paragraph.text)
    }
}

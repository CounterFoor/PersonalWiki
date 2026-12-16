package com.asd.plume.markdown

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 所见即所得样式计划：哪一段画成什么、哪些语法符号被隐藏。
 *
 * 核心规则（与 Typora 一致）：
 * 1. 光标所在行的语法符号可见（[LiveKind.MarkerVisible]），其余行隐藏（[LiveKind.MarkerHidden]）；
 * 2. 文本本身永远不被修改——这里只给区间，渲染层负责上色；
 * 3. 围栏代码块里的内容不做行内解析。
 */
class MarkdownLiveTest {

    private fun kinds(text: String, selStart: Int = -1, selEnd: Int = -1): List<Pair<String, LiveKind>> {
        val runs = liveRuns(text, selStart, selEnd)
        return runs.map { text.substring(it.start, it.end) to it.kind }
    }

    private fun kindOf(text: String, target: String): LiveKind? =
        liveRuns(text, 0, 0).firstOrNull { text.substring(it.start, it.end) == target }?.kind

    @Test
    fun headingMarkerHiddenWhenLineIsInactive() {
        // 光标在第 2 行（索引 5 起），第 1 行的 `# ` 应隐藏
        val text = "# 标题\n正文"
        val runs = liveRuns(text, 5, 5)
        val marker = runs.first { it.start == 0 && it.end == 2 }
        assertEquals(LiveKind.MarkerHidden, marker.kind)
        val body = runs.first { it.start == 2 && it.end == 4 }
        assertEquals(LiveKind.Heading, body.kind)
        assertEquals(1, body.level)
    }

    @Test
    fun headingMarkerVisibleOnActiveLine() {
        val text = "## 标题"
        val runs = liveRuns(text, 5, 5)
        assertEquals(LiveKind.MarkerVisible, runs.first { it.start == 0 && it.end == 3 }.kind)
        assertEquals(LiveKind.Heading, runs.first { it.start == 3 }.kind)
        assertEquals(2, runs.first { it.start == 3 }.level)
    }

    @Test
    fun cursorAtEndOfLineBelongsToThatLine() {
        val text = "# 标题\n正文"
        // 光标停在第一行行尾（索引 4，即换行符位置）→ 仍算第一行的活动行
        val runs = liveRuns(text, 4, 4)
        assertEquals(LiveKind.MarkerVisible, runs.first { it.start == 0 && it.end == 2 }.kind)
    }

    @Test
    fun boldMarkersHiddenOffLineAndTextKeepsBold() {
        val text = "前 **粗体** 后\n下一行"
        val runs = liveRuns(text, text.length, text.length)
        val bold = runs.first { text.substring(it.start, it.end) == "粗体" }
        assertEquals(LiveKind.Bold, bold.kind)
        val markers = runs.filter { text.substring(it.start, it.end) == "**" }
        assertEquals(2, markers.size)
        assertTrue(markers.all { it.kind == LiveKind.MarkerHidden })
    }

    @Test
    fun markersVisibleWhileEditingThatLine() {
        val text = "前 **粗体** 后"
        val runs = liveRuns(text, 5, 5)
        val markers = runs.filter { text.substring(it.start, it.end) == "**" }
        assertTrue(markers.all { it.kind == LiveKind.MarkerVisible })
    }

    @Test
    fun inlineCodeInnerTextIsCode() {
        val text = "用 `code` 写代码\n下一行"
        val runs = liveRuns(text, text.length, text.length)
        assertEquals(LiveKind.InlineCode, runs.first { text.substring(it.start, it.end) == "code" }.kind)
    }

    @Test
    fun linkLabelStyledAndUrlHidden() {
        val text = "见 [文档](a.md) 吧\n下一行"
        val runs = liveRuns(text, text.length, text.length)
        assertEquals(LiveKind.LinkLabel, runs.first { text.substring(it.start, it.end) == "文档" }.kind)
        // `](a.md)` 整段被隐藏
        val hidden = runs.filter { it.kind == LiveKind.MarkerHidden }.joinToString("") { text.substring(it.start, it.end) }
        assertTrue("](a.md)" in hidden)
    }

    @Test
    fun listMarkerAndTaskBoxStyle() {
        val text = "- [ ] 待办\n下一行"
        val runs = liveRuns(text, text.length, text.length)
        assertEquals(LiveKind.ListMarker, runs.first { text.substring(it.start, it.end) == "-" }.kind)
        assertEquals(LiveKind.ListMarker, runs.first { text.substring(it.start, it.end) == "[ ]" }.kind)
        // 列表符号始终可见（不是 MarkerHidden），这样不会看起来像缩进掉了
        assertTrue(runs.none { it.kind == LiveKind.MarkerHidden && it.end <= 8 })
    }

    @Test
    fun orderedListMarkerVisible() {
        val text = "12. 第十二条"
        val runs = liveRuns(text, 0, 0)
        assertEquals(LiveKind.ListMarker, runs.first { text.substring(it.start, it.end) == "12." }.kind)
    }

    @Test
    fun fenceAndCodeBody() {
        val text = "```kotlin\nval a = **x**\n```\n正文"
        val runs = liveRuns(text, text.length, text.length)
        assertTrue(runs.any { it.kind == LiveKind.Fence })
        // 代码块内的 ** 不做粗体解析
        val codeLine = runs.first { text.substring(it.start, it.end).startsWith("val") }
        assertEquals(LiveKind.CodeBlock, codeLine.kind)
        val wholeCode = runs.filter { it.kind == LiveKind.CodeBlock }.joinToString("") { text.substring(it.start, it.end) }
        assertTrue("**x**" in wholeCode, "代码块内容必须原样保留")
    }

    @Test
    fun quoteMarkerAlwaysVisible() {
        val text = "> 引用\n下一行"
        val runs = liveRuns(text, text.length, text.length)
        assertEquals(LiveKind.QuoteMarker, runs.first { text.substring(it.start, it.end) == "> " }.kind)
        assertEquals(LiveKind.QuoteText, runs.first { text.substring(it.start, it.end) == "引用" }.kind)
    }

    @Test
    fun underscoreInsideIdentifierIsNotItalic() {
        val text = "变量 my_var_name 不变\n下一行"
        val runs = liveRuns(text, text.length, text.length)
        assertFalse(runs.any { it.kind == LiveKind.Italic }, "下划线夹在字母之间不算斜体")
        assertFalse(runs.any { it.kind == LiveKind.MarkerHidden }, "也就不该隐藏任何下划线")
    }

    @Test
    fun underscoreItalicAtWordBoundaryWorks() {
        val text = "这是 _斜体_ 文字\n下一行"
        val runs = liveRuns(text, text.length, text.length)
        assertEquals(LiveKind.Italic, runs.first { text.substring(it.start, it.end) == "斜体" }.kind)
    }

    @Test
    fun imageSyntaxStaysVisible() {
        val text = "![图](image://abc)\n下一行"
        val runs = liveRuns(text, text.length, text.length)
        val image = runs.first { text.substring(it.start, it.end).startsWith("![") }
        assertEquals(LiveKind.Dim, image.kind, "编辑框画不了图片，语法必须可见，否则整行像消失了")
    }

    @Test
    fun plainTextShortCircuits() {
        assertTrue(livePlan("普通中文段落，没有任何符号", 0, 0).plain)
        assertFalse(livePlan("# 标题", 0, 0).plain)
        assertTrue(livePlan("", 0, 0).plain)
    }

    @Test
    fun planEqualityTracksActiveLine() {
        assertEquals(livePlan("# a", 0, 0), livePlan("# a", 0, 0))
        // 光标位置不同 → 样式不同（`# ` 由隐藏变可见）
        assertFalse(livePlan("# a\nb", 0, 0) == livePlan("# a\nb", 5, 5))
    }

    @Test
    fun onlyPlainAndMarkerRunsStillCountAsPlain() {
        // 只有活动行的语法符号（`# `）时没有文字样式：可以跳过变换
        assertTrue(livePlan("# ", 0, 1).plain)
        // 列表符号有淡色样式，不能走纯文本快路径
        assertFalse(livePlan("- ", 0, 1).plain)
        assertFalse(livePlan("- **x**", 0, 0).plain)
    }

    @Test
    fun runsStayInBoundsForEveryCursorPosition() {
        val text = "## 标题\n- [x] **粗** 与 `代码`\n> 引用 [链接](u)\n```\ncode\n```\n![图](image://a)\n---"
        for (delta in 0..text.length) {
            val runs = liveRuns(text, delta, delta)
            for (run in runs) {
                assertTrue(run.start >= 0 && run.end <= text.length, "越界：$run")
                assertTrue(run.end > run.start, "空区间：$run")
            }
        }
    }
}

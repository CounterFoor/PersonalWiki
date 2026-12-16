package com.asd.plume.markdown

/**
 * 「所见即所得」编辑的样式计划（纯函数，无 Compose 依赖，方便单测）。
 *
 * 编辑框里的文字永远是原始 Markdown，这里只回答一件事：**哪一段该画成什么样**。
 * 渲染层（`ui/note/MarkdownLiveField.kt`）把每个 [LiveRun] 翻译成 SpanStyle，
 * 文本本身一个字符都不改，所以保存、撤销、输入法、选区都不受影响。
 *
 * 与 Typora 一致的核心规则：**光标所在的行显示源码，其余行隐藏语法符号。**
 * 隐藏用 [LiveKind.MarkerHidden]（渲染层画成透明 + 1sp），显示用 [LiveKind.MarkerVisible]（淡灰）。
 */
internal enum class LiveKind {
    /** 普通正文，不需要任何样式（用于判断「整篇可以跳过变换」）。 */
    Plain,

    /** 标题正文；[LiveRun.level] 为 1~6。 */
    Heading,
    Bold,
    Italic,
    InlineCode,

    /** 链接文字（不含 `[` `](url)`）。 */
    LinkLabel,

    /** 列表符号 / 序号 / 任务框。 */
    ListMarker,

    /** 引用的 `>`：始终可见。 */
    QuoteMarker,
    QuoteText,

    /** 围栏代码块里的内容行。 */
    CodeBlock,

    /** 围栏本身（```lang）：始终可见，淡灰等宽。 */
    Fence,

    /** 始终可见的淡色语法：图片引用、分隔线。 */
    Dim,

    /** 非活动行上的语法符号：渲染层把它们隐藏。 */
    MarkerHidden,

    /** 活动行上的语法符号：淡色显示，方便编辑。 */
    MarkerVisible
}

/** [start, end) 区间内的一段样式。 */
internal data class LiveRun(
    val start: Int,
    val end: Int,
    val kind: LiveKind,
    val level: Int = 0
)

/**
 * 一次计算的结果：整篇的样式段。
 *
 * [plain] 为 true 表示「整篇不需要任何样式」——纯段落、没有语法符号、光标也不在任何需要高亮的行里。
 * 编辑框见到它就跳过 `VisualTransformation`，这样在长文里连续打字不会每帧重建 AnnotatedString。
 * [equals] 用来避免「样式其实没变」时的无谓重绘。
 */
internal class LivePlan(
    internal val runs: List<LiveRun>,
    internal val plain: Boolean
) {
    override fun equals(other: Any?): Boolean =
        other is LivePlan && other.plain == plain && other.runs == runs

    override fun hashCode(): Int = 31 * runs.hashCode() + plain.hashCode()

    override fun toString(): String = "LivePlan(${runs.size} runs, plain=$plain)"
}

/**
 * 计算整篇正文的样式计划。
 *
 * 快路径：文本里没有任何语法符号（`# * _ ` [ ! > -` 与数字序号）时直接返回 plain，
 * 不跑逐行扫描——绝大多数段落属于这一类。
 */
internal fun livePlan(text: String, selStart: Int, selEnd: Int): LivePlan {
    if (text.isEmpty()) return PLAIN_PLAN
    val maybeSyntax = text.any { it in SYNTAX_CHARS }
    if (!maybeSyntax) return PLAIN_PLAN
    val runs = liveRuns(text, selStart, selEnd)
    // 只有「语法符号」（Marker*）的行不需要变换：没有东西可上色，记号也看不见。
    val plain = runs.none { it.stylesText() }
    return LivePlan(runs, plain)
}

private val PLAIN_PLAN = LivePlan(emptyList(), plain = true)

private const val SYNTAX_CHARS = "#*_`[>!-+0123456789|~"

private val HEADING_LINE = Regex("^(#{1,6}) ")
private val LIST_LINE = Regex("""^(\s*)([-*+]|\d+[.)])(\s+)(\[[ xX~!]]\s)?""")

/**
 * 计算整篇正文的样式计划。
 *
 * [selStart]..[selEnd] 是当前选区（光标时两者相等）；选区触及的每一行都算「活动行」。
 */
internal fun liveRuns(text: String, selStart: Int, selEnd: Int): List<LiveRun> {
    val runs = ArrayList<LiveRun>()
    val lo = minOf(selStart, selEnd)
    val hi = maxOf(selStart, selEnd)
    var inFence = false
    var lineStart = 0
    while (true) {
        val newline = text.indexOf('\n', lineStart)
        val lineEnd = if (newline == -1) text.length else newline
        // 光标停在行尾（lineEnd）也属于这一行；下一行的行首是 lineEnd + 1，不会误判。
        val active = lo <= lineEnd && hi >= lineStart
        val line = text.substring(lineStart, lineEnd)
        val trimmed = line.trimStart()

        when {
            trimmed.startsWith("```") -> {
                inFence = !inFence
                runs.mark(lineStart, lineEnd, LiveKind.Fence)
            }

            inFence -> runs.mark(lineStart, lineEnd, LiveKind.CodeBlock)

            else -> scanBlock(runs, text, line, lineStart, lineEnd, active)
        }

        if (newline == -1) break
        lineStart = newline + 1
    }
    return runs
}

private fun scanBlock(
    runs: MutableList<LiveRun>,
    text: String,
    line: String,
    lineStart: Int,
    lineEnd: Int,
    active: Boolean
) {
    val heading = HEADING_LINE.find(line)
    if (heading != null) {
        val markerEnd = lineStart + heading.value.length
        runs.marker(lineStart, markerEnd, active)
        // 标题整行先铺一层「标题字号」，行内样式（粗体 / 行内代码）再叠在上面：
        // 两个区间故意重叠，渲染时后者覆盖前者的同名字段（字号取标题、字重取粗体）。
        runs.mark(markerEnd, lineEnd, LiveKind.Heading, level = heading.groupValues[1].length)
        runs.inline(text, markerEnd, lineEnd, active)
        return
    }

    if (line.startsWith(">")) {
        val markerEnd = lineStart + if (line.startsWith("> ")) 2 else 1
        runs.mark(lineStart, markerEnd, LiveKind.QuoteMarker)
        runs.mark(markerEnd, lineEnd, LiveKind.QuoteText)
        runs.inline(text, markerEnd, lineEnd, active)
        return
    }

    val compact = line.filter { !it.isWhitespace() }
    if (compact.length >= 3 && compact[0] in "-*_" && compact.all { it == compact[0] }) {
        runs.mark(lineStart, lineEnd, LiveKind.Dim)
        return
    }

    val list = LIST_LINE.find(line)
    if (list != null) {
        val indent = list.groupValues[1].length
        val markerEnd = lineStart + indent + list.groupValues[2].length
        runs.mark(lineStart + indent, markerEnd, LiveKind.ListMarker)
        val task = list.groups[4]
        if (task != null) {
            // 任务框 `[ ]` / `[x]`：与列表符号同色，让「待办」一眼可见。
            runs.mark(lineStart + task.range.first, lineStart + task.range.first + 3, LiveKind.ListMarker)
        }
        runs.inline(text, lineStart + list.value.length, lineEnd, active)
        return
    }

    // 段落（含普通行）：没有任何语法符号就是 Plain，让整篇可以走快路径。
    val indent = line.length - line.trimStart().length
    val blockStart = lineStart + indent
    val block = line.substring(indent)
    if (block.none { it in SYNTAX_CHARS }) {
        runs.mark(blockStart, lineEnd, LiveKind.Plain)
    } else {
        runs.inline(text, lineStart, lineEnd, active)
    }
}

/** 一段是否带有「文字样式」（Plain 与两个 Marker 都不算）：判断整篇是否需要变换时用。 */
private fun LiveRun.stylesText(): Boolean = when (kind) {
    LiveKind.Plain, LiveKind.MarkerHidden, LiveKind.MarkerVisible -> false
    else -> true
}

/** 行内：粗体、行内代码、图片、链接、斜体。沿用渲染器同一条 [INLINE_PATTERN]，两边不会各演化各的。 */
private fun MutableList<LiveRun>.inline(text: String, from: Int, to: Int, active: Boolean) {
    if (to <= from) return
    for (match in INLINE_PATTERN.findAll(text.substring(from, to))) {
        val start = from + match.range.first
        val end = from + match.range.last + 1
        val groups = match.groups
        when {
            // 1 = **粗体**
            groups[1] != null -> {
                marker(start, start + 2, active)
                mark(start + 2, end - 2, LiveKind.Bold)
                marker(end - 2, end, active)
            }

            // 2 = `行内代码`
            groups[2] != null -> {
                marker(start, start + 1, active)
                mark(start + 1, end - 1, LiveKind.InlineCode)
                marker(end - 1, end, active)
            }

            // 3 = ![alt](url)：图片语法始终可见（编辑框里画不了图片，隐藏会让整行像消失了）
            groups[3] != null -> mark(start, end, LiveKind.Dim)

            // 5 = [文字](链接)
            groups[5] != null -> {
                val labelStart = start + 1
                val labelEnd = labelStart + groups[5]!!.value.length
                marker(start, labelStart, active)
                mark(labelStart, labelEnd, LiveKind.LinkLabel)
                marker(labelEnd, end, active)
            }

            // 7 = *斜体*，8 = _斜体_
            groups[7] != null || groups[8] != null -> {
                // `_` 紧贴字母 / 数字时是标识符的一部分（my_var_name），不是斜体：
                // 否则非活动行会把下划线藏掉，代码名字看起来被「吃」了。
                val underscore = groups[8] != null
                val glued = underscore &&
                    (text.getOrNull(start - 1)?.isLetterOrDigit() == true ||
                        text.getOrNull(end)?.isLetterOrDigit() == true)
                if (!glued) {
                    marker(start, start + 1, active)
                    mark(start + 1, end - 1, LiveKind.Italic)
                    marker(end - 1, end, active)
                }
            }
        }
    }
}

private fun MutableList<LiveRun>.marker(start: Int, end: Int, active: Boolean) =
    mark(start, end, if (active) LiveKind.MarkerVisible else LiveKind.MarkerHidden)

/**
 * 记一段样式。
 *
 * 名字刻意不叫 `add`：`MutableList.add` 是成员函数，同名扩展容易读错。
 * 允许区间重叠（标题整行 + 行内样式），渲染时按加入顺序覆盖。
 */
private fun MutableList<LiveRun>.mark(start: Int, end: Int, kind: LiveKind, level: Int = 0) {
    if (end > start) add(LiveRun(start, end, kind, level))
}

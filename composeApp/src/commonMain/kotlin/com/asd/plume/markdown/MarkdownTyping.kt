package com.asd.plume.markdown

import kotlin.math.max
import kotlin.math.min

/** 带选区的编辑结果（格式化操作用）：新正文 + 选区。光标时 [selStart] == [selEnd]。 */
data class MarkdownSelectionEdit(val text: String, val selStart: Int, val selEnd: Int)

/** 行首前缀类操作：列表 / 待办 / 引用。 */
enum class LinePrefix { Bullet, Numbered, Task, Quote }

/**
 * Typora 式的「打字手感」：全部是纯函数，输入输出都是字符串与下标，方便单测。
 *
 * 分两类：
 * - [afterChange]：每次文本变化后跑一遍，处理回车续列表、括号配对 / 跳过。
 *   靠「新旧文本只差一个字符」来判断，因此硬键盘、软键盘、输入法提交都走同一条路径；
 * - 格式化（[toggleWrap] / [setHeading] / [toggleLinePrefix] / [insertLink]）：快捷键与格式栏共用。
 */
/** 格式栏 / 快捷键的动作；[apply] 是纯函数，UI 只负责把结果写回输入框。 */
enum class MarkdownFormat {
    Bold, Italic, Code, InlineLink, H1, H2, H3, Bullet, Numbered, Task, Quote;

    fun apply(text: String, selStart: Int, selEnd: Int): MarkdownSelectionEdit = when (this) {
        Bold -> MarkdownTyping.toggleWrap(text, selStart, selEnd, "**")
        Italic -> MarkdownTyping.toggleWrap(text, selStart, selEnd, "*")
        Code -> MarkdownTyping.toggleWrap(text, selStart, selEnd, "`")
        InlineLink -> MarkdownTyping.insertLink(text, selStart, selEnd)
        H1 -> MarkdownTyping.setHeading(text, selStart, 1)
        H2 -> MarkdownTyping.setHeading(text, selStart, 2)
        H3 -> MarkdownTyping.setHeading(text, selStart, 3)
        Bullet -> MarkdownTyping.toggleLinePrefix(text, selStart, selEnd, LinePrefix.Bullet)
        Numbered -> MarkdownTyping.toggleLinePrefix(text, selStart, selEnd, LinePrefix.Numbered)
        Task -> MarkdownTyping.toggleLinePrefix(text, selStart, selEnd, LinePrefix.Task)
        Quote -> MarkdownTyping.toggleLinePrefix(text, selStart, selEnd, LinePrefix.Quote)
    }
}

object MarkdownTyping {

    private val LIST = Regex("""^(\s*)([-*+]|\d+[.)])(\s+)(\[[ xX~!]] )?(.*)$""")
    private val QUOTE = Regex("""^(\s*>\s?)(.*)$""")
    private val HEADING = Regex("^(#{1,6}) ")
    private val ANY_PREFIX = Regex("""^(\s*)(?:[-*+]\s+(?:\[[ xX~!]] )?|\d+[.)]\s+|>\s?)""")
    private val BULLET_PREFIX = Regex("""^(\s*)[-*+]\s+""")
    private val TASK_PREFIX = Regex("""^(\s*)[-*+]\s+\[[ xX~!]]\s+""")
    private val NUMBERED_PREFIX = Regex("""^(\s*)\d+[.)]\s+""")
    private val QUOTE_PREFIX = Regex("""^(\s*)>\s?""")

    // ---------------------------------------------------------------------------------------
    // 打字过程中的自动处理
    // ---------------------------------------------------------------------------------------

    /**
     * 文本从 [oldText] 变成 [newText]、光标落在 [cursor] 时，是否需要「再改一下」。
     * 返回 null 表示不干预。输入法组词中（[composing]）一律不干预。
     */
    fun afterChange(oldText: String, newText: String, cursor: Int, composing: Boolean): MarkdownTextEdit? {
        if (composing || newText.length != oldText.length + 1) return null
        // 光标必须紧跟新插入的字符（不论在行尾还是行中）。输入法「选区替换」可能把光标放在别处，
        // 这时不能按「光标前一个字符」去猜，否则会把已有的列表符号重复一遍。
        val index = cursor - 1
        if (index < 0 || index >= newText.length) return null
        if (newText.removeRange(index, index + 1) != oldText) return null
        return when (val ch = newText[index]) {
            '\n' -> continueBlock(newText, index)
            '`' -> overtype(oldText, index, ch) ?: autoPair(newText, index, ch)
            '(', '[', '{' -> autoPair(newText, index, ch)
            ')', ']', '}' -> overtype(oldText, index, ch)
            else -> null
        }
    }

    /** 回车：续写列表 / 待办 / 引用；空项再回车则结束这一段。围栏代码块内不处理。 */
    private fun continueBlock(text: String, newlineIndex: Int): MarkdownTextEdit? {
        val lineStart = text.lastIndexOf('\n', newlineIndex - 1) + 1
        if (insideFence(text, lineStart)) return null
        val line = text.substring(lineStart, newlineIndex)

        val list = LIST.matchEntire(line)
        if (list != null) {
            if (list.groupValues[5].isBlank()) return endBlock(text, lineStart, newlineIndex)
            val indent = list.groupValues[1]
            val rawMarker = list.groupValues[2]
            val marker = rawMarker.takeWhile { it.isDigit() }.let { digits ->
                if (digits.isEmpty()) rawMarker else "${digits.toInt() + 1}${rawMarker.last()}"
            }
            val task = if (list.groups[4] != null) "[ ] " else ""
            return insertAfterNewline(text, newlineIndex, indent + marker + list.groupValues[3] + task)
        }

        val quote = QUOTE.matchEntire(line)
        if (quote != null) {
            if (quote.groupValues[2].isBlank()) return endBlock(text, lineStart, newlineIndex)
            return insertAfterNewline(text, newlineIndex, quote.groupValues[1])
        }
        return null
    }

    private fun insertAfterNewline(text: String, newlineIndex: Int, prefix: String): MarkdownTextEdit {
        val at = newlineIndex + 1
        return MarkdownTextEdit(text.substring(0, at) + prefix + text.substring(at), at + prefix.length)
    }

    /**
     * 空列表项 / 空引用上回车：清掉这一行，光标停在它上方的空行上。
     *
     * 「清掉这一行」= 保留前面的内容与行尾换行、删掉 `- ` / `> ` 与这次输入的空行，
     * 于是光标落在新的一行开头，再敲字就是普通段落——与 Typora 一致。
     */
    private fun endBlock(text: String, lineStart: Int, newlineIndex: Int) =
        MarkdownTextEdit(text.substring(0, lineStart) + text.substring(newlineIndex + 1), lineStart)

    /** 当前位置之前有奇数个 ``` 围栏行，说明光标在代码块里。 */
    private fun insideFence(text: String, upTo: Int): Boolean {
        var count = 0
        for (line in text.substring(0, upTo).lines()) {
            if (line.trimStart().startsWith("```")) count++
        }
        return count % 2 == 1
    }

    /**
     * 输入 `(` `[` `{` `` ` `` 时补上闭合符，光标停在中间。
     * 后面紧跟字母 / 汉字时不补（用户多半是在已有文字前面加括号）；
     * 连续输入第三个反引号时也不补，这样敲 ``` 恰好得到三个反引号。
     */
    private fun autoPair(text: String, index: Int, ch: Char): MarkdownTextEdit? {
        if (ch == '`' && text.getOrNull(index - 1) == '`') return null
        val next = text.getOrNull(index + 1)
        if (next != null && !next.isWhitespace() && next !in ")]}") return null
        val closer = when (ch) {
            '(' -> ')'
            '[' -> ']'
            '{' -> '}'
            else -> '`'
        }
        val at = index + 1
        return MarkdownTextEdit(text.substring(0, at) + closer + text.substring(at), at)
    }

    /** 输入的闭合符正好等于光标后的字符：不重复插入，只是光标越过它。 */
    private fun overtype(oldText: String, index: Int, ch: Char): MarkdownTextEdit? =
        if (oldText.getOrNull(index) == ch) MarkdownTextEdit(oldText, index + 1) else null

    // ---------------------------------------------------------------------------------------
    // 格式化：快捷键与格式栏共用
    // ---------------------------------------------------------------------------------------

    /**
     * 行内标记的开关（粗体 `**`、斜体 `*`、行内代码 `` ` ``）。
     * - 已被标记包住（选区内外任一种）→ 去掉；
     * - 否则 → 包上；空选区时插入一对标记并把光标放进去。
     */
    fun toggleWrap(text: String, selStart: Int, selEnd: Int, marker: String): MarkdownSelectionEdit {
        val lo = min(selStart, selEnd).coerceIn(0, text.length)
        val hi = max(selStart, selEnd).coerceIn(lo, text.length)
        val m = marker.length

        if (lo == hi) {
            val inPair = lo >= m && text.startsWith(marker, lo - m) && text.startsWith(marker, lo)
            return if (inPair) {
                MarkdownSelectionEdit(text.removeRange(lo - m, lo + m), lo - m, lo - m)
            } else {
                MarkdownSelectionEdit(text.substring(0, lo) + marker + marker + text.substring(lo), lo + m, lo + m)
            }
        }

        // 单字符标记（*）紧挨着另一个同字符时属于更长的标记（**粗体**），不能当作斜体拆。
        val singleChar = m == 1
        val outside = lo >= m && hi + m <= text.length &&
            text.startsWith(marker, lo - m) && text.startsWith(marker, hi) &&
            !(singleChar && (text.getOrNull(lo - m - 1) == marker[0] || text.getOrNull(hi + m) == marker[0]))
        if (outside) {
            val removed = text.substring(0, lo - m) + text.substring(lo, hi) + text.substring(hi + m)
            return MarkdownSelectionEdit(removed, lo - m, hi - m)
        }

        val selected = text.substring(lo, hi)
        // 单字符标记（*）套在更长的标记（**粗体**）外面时不能拆：拆掉一层就偷走了粗体的星号。
        val insideLongerMarker = singleChar && selected.length > 2 * m &&
            selected.getOrNull(m) == marker[0] && selected.getOrNull(selected.length - m - 1) == marker[0]
        if (!insideLongerMarker && selected.length >= 2 * m && selected.startsWith(marker) && selected.endsWith(marker)) {
            val inner = selected.substring(m, selected.length - m)
            return MarkdownSelectionEdit(text.substring(0, lo) + inner + text.substring(hi), lo, lo + inner.length)
        }

        return MarkdownSelectionEdit(
            text.substring(0, lo) + marker + selected + marker + text.substring(hi),
            lo + m,
            hi + m
        )
    }

    /** 把光标所在行设为 [level] 级标题；已经是该级别则取消；[level] = 0 恒为取消。 */
    fun setHeading(text: String, position: Int, level: Int): MarkdownSelectionEdit {
        val pos = position.coerceIn(0, text.length)
        val lineStart = text.lastIndexOf('\n', pos - 1) + 1
        val lineEnd = text.indexOf('\n', pos).let { if (it == -1) text.length else it }
        val line = text.substring(lineStart, lineEnd)
        val existing = HEADING.find(line)
        val current = existing?.groupValues?.get(1)?.length ?: 0
        val stripped = if (existing != null) line.removePrefix(existing.value) else line
        val target = if (level <= 0 || level == current) 0 else level.coerceAtMost(6)
        val newLine = (if (target > 0) "#".repeat(target) + " " else "") + stripped
        val cursor = (pos + newLine.length - line.length).coerceIn(lineStart, lineStart + newLine.length)
        return MarkdownSelectionEdit(
            text.substring(0, lineStart) + newLine + text.substring(lineEnd),
            cursor,
            cursor
        )
    }

    /**
     * 给选区覆盖到的每一行加 / 去列表、待办、引用前缀。
     * 所有非空行都已经是该类型 → 去掉；否则先清掉旧前缀再统一加上（有序列表从 1 起编号）。
     */
    fun toggleLinePrefix(text: String, selStart: Int, selEnd: Int, kind: LinePrefix): MarkdownSelectionEdit {
        val lo = min(selStart, selEnd).coerceIn(0, text.length)
        val hi = max(selStart, selEnd).coerceIn(lo, text.length)
        val blockStart = text.lastIndexOf('\n', lo - 1) + 1
        val blockEnd = text.indexOf('\n', hi).let { if (it == -1) text.length else it }
        val lines = text.substring(blockStart, blockEnd).split('\n')

        val matcher = when (kind) {
            LinePrefix.Bullet -> BULLET_PREFIX
            LinePrefix.Task -> TASK_PREFIX
            LinePrefix.Numbered -> NUMBERED_PREFIX
            LinePrefix.Quote -> QUOTE_PREFIX
        }
        fun has(line: String): Boolean = when (kind) {
            // 待办也以 "- " 开头：判断「普通列表」时必须排除它
            LinePrefix.Bullet -> BULLET_PREFIX.containsMatchIn(line) && !TASK_PREFIX.containsMatchIn(line)
            else -> matcher.containsMatchIn(line)
        }

        val content = lines.filter { it.isNotBlank() }
        val remove = content.isNotEmpty() && content.all(::has)
        var number = 0
        val result = lines.map { line ->
            if (line.isBlank()) return@map line
            val any = ANY_PREFIX.find(line)
            val indent = any?.groupValues?.get(1) ?: line.takeWhile { it == ' ' || it == '\t' }
            val body = if (any != null) line.removePrefix(any.value) else line.removePrefix(indent)
            if (remove) {
                indent + body
            } else {
                val prefix = when (kind) {
                    LinePrefix.Bullet -> "- "
                    LinePrefix.Task -> "- [ ] "
                    LinePrefix.Quote -> "> "
                    LinePrefix.Numbered -> "${++number}. "
                }
                indent + prefix + body
            }
        }
        val replaced = result.joinToString("\n")
        val newText = text.substring(0, blockStart) + replaced + text.substring(blockEnd)

        return if (lo == hi) {
            val cursor = (lo + replaced.length - (blockEnd - blockStart)).coerceIn(blockStart, blockStart + replaced.length)
            MarkdownSelectionEdit(newText, cursor, cursor)
        } else {
            MarkdownSelectionEdit(newText, blockStart, blockStart + replaced.length)
        }
    }

    /** 插入链接：有选区 → `[选区]()` 光标进括号；没有 → `[]()` 光标进方括号。 */
    fun insertLink(text: String, selStart: Int, selEnd: Int): MarkdownSelectionEdit {
        val lo = min(selStart, selEnd).coerceIn(0, text.length)
        val hi = max(selStart, selEnd).coerceIn(lo, text.length)
        val selected = text.substring(lo, hi)
        val newText = text.substring(0, lo) + "[" + selected + "]()" + text.substring(hi)
        val cursor = if (selected.isEmpty()) lo + 1 else lo + selected.length + 3
        return MarkdownSelectionEdit(newText, cursor, cursor)
    }
}

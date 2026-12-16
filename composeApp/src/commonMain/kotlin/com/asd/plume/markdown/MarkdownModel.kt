package com.asd.plume.markdown

import com.asd.plume.image.MarkdownImages

/**
 * 轻量 Markdown 解析模型（KMP 共用，桌面/Android/iOS/鸿蒙跑同一份）。
 *
 * 只覆盖羽记实际会写到的构型：分节标题、段落、列表与任务字形、表格、
 * 代码块（含 mermaid）、引用块、独立成行的本地图片引用，以及
 * 粗体 / 斜体 / 行内代码 / 链接四种行内样式。
 *
 * 刻意不引入 markdown 库：端侧只需要「读得懂、写得了」，不需要完整 CommonMark；
 * 也避免 WebView 或平台不兼容的依赖。
 */
internal sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Bullet(val text: String, val glyph: String?) : MdBlock
    data class Code(val language: String, val text: String) : MdBlock
    data class Table(val rows: List<List<String>>) : MdBlock
    data class Quote(val text: String) : MdBlock

    /** 独立成行的本地图片引用：`![alt](image://<id>)`。 */
    data class Image(val id: String, val alt: String) : MdBlock
}

/** 行内样式的最小模型：渲染层负责把它翻译成 AnnotatedString。 */
internal sealed interface MdInline {
    data class Plain(val text: String) : MdInline
    data class Bold(val text: String) : MdInline
    data class Italic(val text: String) : MdInline
    data class Code(val text: String) : MdInline
    data class Link(val label: String, val target: String) : MdInline

    /**
     * 夹在段落里的图片引用（不是独立一行）。行内不画图片，
     * 退化成「🖼 alt」的可读文本，避免段落排版被撑坏。
     */
    data class InlineImage(val id: String, val alt: String) : MdInline
}

internal fun mdBlocks(body: String): List<MdBlock> = parseBlocks(body)

private val TASK_GLYPHS = listOf("- [ ]" to "☐", "- [~]" to "◐", "- [x]" to "☑", "- [X]" to "☑", "- [!]" to "⚠")

/**
 * 有序列表项：`1. 内容` 或 `1) 内容`。第 1 组是序号（glyph），第 2 组是正文。
 * 至少要求一个空白，避免把 `3.14` 这类小数误判成列表。
 */
private val ORDERED_ITEM = Regex("""^(\d+[.)])\s+(.*)$""")

internal fun parseBlocks(body: String): List<MdBlock> {
    val blocks = mutableListOf<MdBlock>()
    val lines = body.lines()
    var i = 0
    while (i < lines.size) {
        val raw = lines[i]
        val line = raw.trimEnd()

        if (line.startsWith("```")) {
            val language = line.removePrefix("```").trim()
            val code = mutableListOf<String>()
            i++
            while (i < lines.size && !lines[i].trimEnd().startsWith("```")) {
                code += lines[i]
                i++
            }
            blocks += MdBlock.Code(language, code.joinToString("\n"))
            i++
            continue
        }

        if (line.trimStart().startsWith("|")) {
            val rows = mutableListOf<List<String>>()
            while (i < lines.size && lines[i].trimStart().startsWith("|")) {
                val cells = lines[i].trim().trim('|').split('|').map { it.trim() }
                val isSeparator = cells.all { it.isNotEmpty() && it.all { ch -> ch == '-' || ch == ':' } }
                if (!isSeparator) rows += cells
                i++
            }
            blocks += MdBlock.Table(rows)
            continue
        }

        // 独立成行的图片引用走 Image 块；段落里的图片交给行内解析降级显示。
        val imageRef = MarkdownImages.parseReference(line)
        if (imageRef != null) {
            blocks += MdBlock.Image(imageRef.id, imageRef.alt)
            i++
            continue
        }

        val trimmed = line.trimStart()
        when {
            // 标题级别必须逐级区分：# = 1、## = 2，依此类推（此前 # 被当成 2，导致 H1/H2 同字号）。
            line.startsWith("###### ") -> blocks += MdBlock.Heading(6, line.removePrefix("###### ").trim())
            line.startsWith("##### ") -> blocks += MdBlock.Heading(5, line.removePrefix("##### ").trim())
            line.startsWith("#### ") -> blocks += MdBlock.Heading(4, line.removePrefix("#### ").trim())
            line.startsWith("### ") -> blocks += MdBlock.Heading(3, line.removePrefix("### ").trim())
            line.startsWith("## ") -> blocks += MdBlock.Heading(2, line.removePrefix("## ").trim())
            line.startsWith("# ") -> blocks += MdBlock.Heading(1, line.removePrefix("# ").trim())
            line.startsWith("> ") -> blocks += MdBlock.Quote(renderCitations(line.removePrefix("> ")))
            trimmed.startsWith("- [^") || Regex("""^\[\^[^\]]+]:""").containsMatchIn(trimmed) -> Unit
            trimmed.startsWith("- ") -> {
                val content = trimmed.removePrefix("- ")
                val glyph = TASK_GLYPHS.firstOrNull { trimmed.startsWith(it.first) }?.second
                val text = if (glyph != null) {
                    trimmed.removePrefix(TASK_GLYPHS.first { trimmed.startsWith(it.first) }.first).trim()
                } else {
                    content
                }
                blocks += MdBlock.Bullet(renderCitations(text), glyph)
            }

            trimmed.startsWith("* ") -> blocks += MdBlock.Bullet(renderCitations(trimmed.removePrefix("* ")), null)
            line.isBlank() -> Unit
            else -> {
                // 有序列表：序号只保留在 glyph 里，正文去掉 `N.` / `N)` 前缀，
                // 否则渲染层会拼成「1. 1. first」。
                val ordered = ORDERED_ITEM.matchEntire(trimmed)
                if (ordered != null) {
                    blocks += MdBlock.Bullet(
                        text = renderCitations(ordered.groupValues[2].trim()),
                        glyph = ordered.groupValues[1]
                    )
                } else {
                    blocks += MdBlock.Paragraph(renderCitations(line))
                }
            }
        }
        i++
    }
    return blocks
}

/**
 * 行内 Markdown 解析：`**粗体**`、`*斜体*` / `_斜体_`、`` `代码` ``、
 * `[文字](链接)` 与 `![alt](image://id)`（行内降级为文字）。
 *
 * 渲染与测试共用这一份解析结果，避免两处正则各自演化。
 */
internal fun parseInline(raw: String): List<MdInline> {
    val spans = mutableListOf<MdInline>()
    var index = 0
    for (match in INLINE_PATTERN.findAll(raw)) {
        if (match.range.first > index) {
            spans += MdInline.Plain(raw.substring(index, match.range.first))
        }
        val bold = match.groups[1]
        val code = match.groups[2]
        val imageAlt = match.groups[3]
        val imageTarget = match.groups[4]
        val linkLabel = match.groups[5]
        val linkTarget = match.groups[6]
        val starItalic = match.groups[7]
        val underscoreItalic = match.groups[8]
        when {
            bold != null -> spans += MdInline.Bold(bold.value)
            code != null -> spans += MdInline.Code(code.value)
            imageAlt != null && imageTarget != null -> {
                val id = imageTarget.value.removePrefix(MarkdownImages.SCHEME)
                val alt = imageAlt.value.ifBlank { "图片" }
                if (imageTarget.value.startsWith(MarkdownImages.SCHEME) && MarkdownImages.isValidId(id)) {
                    spans += MdInline.InlineImage(id, alt)
                } else {
                    spans += MdInline.Plain("🖼 $alt")
                }
            }
            linkLabel != null && linkTarget != null -> spans += MdInline.Link(linkLabel.value, linkTarget.value)
            starItalic != null -> spans += MdInline.Italic(starItalic.value)
            underscoreItalic != null -> spans += MdInline.Italic(underscoreItalic.value)
        }
        index = match.range.last + 1
    }
    if (index < raw.length) spans += MdInline.Plain(raw.substring(index))
    return spans
}

/** 行内链接只保留可读文本：`[KMP](concepts/kmp.md)` → `KMP`。 */
internal fun stripInlineLinks(text: String): String =
    Regex("""\[([^\]]*)]\([^)]*\)""").replace(text) { it.groupValues[1] }

internal fun renderCitations(text: String): String =
    Regex("""\[\^([^\]]+)]""").replace(text) { "[${it.groupValues[1]}]" }

/**
 * 顺序很重要：图片在链接前，粗体在斜体前，否则 `![a](b)` 会被当成链接、
 * `**x**` 会被当成两段斜体。
 */
internal val INLINE_PATTERN = Regex(
    """\*\*(.+?)\*\*|`([^`]+)`|!\[([^\]]*)]\(([^)]*)\)|\[([^\]]*)]\(([^)]*)\)|\*([^*\n]+)\*|_([^_\n]+)_"""
)

package com.personalwiki.ui.wiki

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

/**
 * 轻量 markdown 渲染器（KMP 共用，不依赖 WebView）。
 *
 * 只渲染 llmwiki 页面规范里出现的构型：`##` 分节、列表与任务字形、表格、
 * 代码块（含 mermaid）、引用块与脚注。刻意不引入 markdown 库：
 * 移动端只需要「读得懂」，不需要完整 CommonMark。
 */
@Composable
fun MarkdownBody(
    body: String,
    modifier: Modifier = Modifier
) {
    val blocks = mdBlocks(body)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (block in blocks) {
            when (block) {
                is MdBlock.Heading -> Text(
                    text = block.text,
                    style = if (block.level == 2) {
                        MaterialTheme.typography.titleMedium
                    } else {
                        MaterialTheme.typography.titleSmall
                    },
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = if (block.level == 2) 12.dp else 6.dp)
                )

                is MdBlock.Paragraph -> Text(
                    text = inlineMarkdown(block.text),
                    style = MaterialTheme.typography.bodyMedium
                )

                is MdBlock.Bullet -> Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = block.glyph ?: "•",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    Text(
                        text = inlineMarkdown(block.text),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                is MdBlock.Code -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(10.dp)
                ) {
                    if (block.language.isNotBlank()) {
                        Text(
                            text = if (block.language == "mermaid") "关系图（mermaid）" else block.language,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = block.text,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace
                    )
                }

                is MdBlock.Table -> MdTable(block.rows)

                is MdBlock.Quote -> Text(
                    text = "｜ " + stripInlineLinks(block.text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun MdTable(rows: List<List<String>>) {
    if (rows.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        rows.forEachIndexed { index, cells ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                cells.forEachIndexed { cellIndex, cell ->
                    Text(
                        text = cell,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (index == 0) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.weight(if (cellIndex == 0) 1.2f else 1f)
                    )
                }
            }
        }
    }
}

/** 行内链接只保留可读文本：`[KMP](concepts/kmp.md)` → `KMP`。 */
private fun stripInlineLinks(text: String): String =
    Regex("""\[([^\]]*)]\([^)]*\)""").replace(text) { it.groupValues[1] }

private fun renderCitations(text: String): String =
    Regex("""\[\^([^\]]+)]""").replace(text) { "[${it.groupValues[1]}]" }

internal sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Bullet(val text: String, val glyph: String?) : MdBlock
    data class Code(val language: String, val text: String) : MdBlock
    data class Table(val rows: List<List<String>>) : MdBlock
    data class Quote(val text: String) : MdBlock
}

internal fun mdBlocks(body: String): List<MdBlock> = parseBlocks(body)

private val TASK_GLYPHS = listOf("- [ ]" to "☐", "- [~]" to "◐", "- [x]" to "☑", "- [X]" to "☑", "- [!]" to "⚠")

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

        val trimmed = line.trimStart()
        when {
            line.startsWith("### ") -> blocks += MdBlock.Heading(3, line.removePrefix("### ").trim())
            line.startsWith("## ") -> blocks += MdBlock.Heading(2, line.removePrefix("## ").trim())
            line.startsWith("# ") -> blocks += MdBlock.Heading(2, line.removePrefix("# ").trim())
            line.startsWith("> ") -> blocks += MdBlock.Quote(renderCitations(line.removePrefix("> ")))
            trimmed.startsWith("- [^") || Regex("""^\[\^[^\]]+]:""").containsMatchIn(trimmed) -> Unit
            trimmed.startsWith("- ") -> {
                val content = trimmed.removePrefix("- ")
                val glyph = TASK_GLYPHS.firstOrNull { trimmed.startsWith(it.first) }?.second
                val text = if (glyph != null) trimmed.removePrefix(TASK_GLYPHS.first { trimmed.startsWith(it.first) }.first).trim() else content
                blocks += MdBlock.Bullet(renderCitations(text), glyph)
            }

            trimmed.startsWith("* ") -> blocks += MdBlock.Bullet(renderCitations(trimmed.removePrefix("* ")), null)
            Regex("""^\d+\.\s""").containsMatchIn(trimmed) ->
                blocks += MdBlock.Bullet(renderCitations(trimmed), trimmed.substringBefore(' '))
            line.isBlank() -> Unit
            else -> blocks += MdBlock.Paragraph(renderCitations(line))
        }
        i++
    }
    return blocks
}

/**
 * 行内 markdown → AnnotatedString：目前处理 **粗体** 与 `行内代码`。
 *
 * 之前段落只做了去链接的纯文本渲染，于是 `**…**` 会原样露出星号；
 * 这里补上最小的行内样式。
 */
private val INLINE_STYLE = Regex("\\*\\*(.+?)\\*\\*|`([^`]+)`")

private fun inlineMarkdown(raw: String): AnnotatedString = buildAnnotatedString {
    var index = 0
    for (match in INLINE_STYLE.findAll(raw)) {
        append(stripInlineLinks(raw.substring(index, match.range.first)))
        val bold = match.groups[1]
        val code = match.groups[2]
        when {
            bold != null -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                append(stripInlineLinks(bold.value))
            }
            code != null -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) {
                append(code.value)
            }
        }
        index = match.range.last + 1
    }
    append(stripInlineLinks(raw.substring(index)))
}

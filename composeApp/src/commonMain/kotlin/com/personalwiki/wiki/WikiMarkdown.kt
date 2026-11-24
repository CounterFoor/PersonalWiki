package com.personalwiki.wiki

/**
 * 移植自 llmwiki 的 `api/services/references.py` 与 `mcp/tools/guide.py` 的解析规则：
 * - frontmatter 是页面元数据的唯一来源（title / description / date / tags）；
 * - 引用一律用 markdown 脚注 `[^1]: paper.pdf, p.3`；
 * - 跨页链接是普通 markdown 链接，目标为 wiki 路径。
 *
 * 这里刻意不引入 YAML 库：页面 frontmatter 只有 4 个字段，手写 30 行解析器
 * 比多一个跨平台依赖更稳（KMP 侧 YAML 库在 ohos 目标上未必有产物）。
 */
data class Frontmatter(
    val title: String,
    val description: String,
    val date: String,
    val tags: List<String>
) {
    /** 缺少的必填字段（按 llmwiki 的规范 title/description/date/tags 都要有）。 */
    val missingFields: List<String>
        get() = buildList {
            if (title.isBlank()) add("title")
            if (description.isBlank()) add("description")
            if (date.isBlank()) add("date")
            if (tags.isEmpty()) add("tags")
        }
}

data class ParsedFrontmatter(
    val frontmatter: Frontmatter?,
    val body: String
)

/** `[^1]: attention-paper.pdf, p.3` 的解析结果。 */
data class Citation(
    val marker: String,
    val raw: String,
    val filename: String,
    val page: Int?,
    /** 引用里 ` - ` 之后可能有的补充说明。 */
    val note: String?
)

data class ParsedPage(
    val frontmatter: Frontmatter?,
    val body: String,
    val citations: List<Citation>,
    val links: List<String>
)

object WikiMarkdown {

    private val FRONTMATTER_DELIMITER = Regex("""^---\s*$""", RegexOption.MULTILINE)

    /** 解析 frontmatter；没有 frontmatter 时返回 null 且 body 保持原文。 */
    fun splitFrontmatter(content: String): ParsedFrontmatter {
        val normalized = content.removePrefix("\uFEFF")
        val trimmed = normalized.trimStart('\n', '\r')
        if (!trimmed.startsWith("---")) return ParsedFrontmatter(null, content)

        val firstLineEnd = trimmed.indexOf('\n')
        if (firstLineEnd < 0) return ParsedFrontmatter(null, content)

        val rest = trimmed.substring(firstLineEnd + 1)
        val close = FRONTMATTER_DELIMITER.find(rest) ?: return ParsedFrontmatter(null, content)
        val header = rest.substring(0, close.range.first).trim('\n', '\r')
        val body = rest.substring(close.range.last + 1).trimStart('\n', '\r')
        return ParsedFrontmatter(parseFrontmatterBlock(header), body)
    }

    /** 逐行解析 `key: value`；`tags` 支持行内 `[a, b]` 与块状 `- a` 两种写法。 */
    fun parseFrontmatterBlock(header: String): Frontmatter {
        var title = ""
        var description = ""
        var date = ""
        var tags = emptyList<String>()
        val pendingList = mutableListOf<String>()
        var collectingTags = false

        for (rawLine in header.lines()) {
            val line = rawLine.trimEnd()
            if (line.isBlank()) continue
            val isListItem = line.trimStart().startsWith("- ")
            if (isListItem && collectingTags) {
                pendingList += unquote(line.trimStart().removePrefix("- ").trim())
                continue
            }
            collectingTags = false

            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val key = line.substring(0, colon).trim().lowercase()
            val value = line.substring(colon + 1).trim()
            when (key) {
                "title" -> title = unquote(value)
                "description" -> description = unquote(value)
                "date" -> date = unquote(value)
                "tags" -> {
                    val inline = parseInlineList(value)
                    if (inline.isNotEmpty()) {
                        tags = inline
                    } else {
                        collectingTags = true
                    }
                }
            }
        }
        if (tags.isEmpty() && pendingList.isNotEmpty()) tags = pendingList.toList()
        return Frontmatter(title = title, description = description, date = date, tags = tags)
    }

    private fun parseInlineList(value: String): List<String> {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return emptyList()
        val inner = when {
            trimmed.startsWith("[") && trimmed.endsWith("]") -> trimmed.substring(1, trimmed.length - 1)
            else -> trimmed
        }
        return inner.split(',')
            .map { unquote(it.trim()) }
            .filter { it.isNotEmpty() }
    }

    private fun unquote(value: String): String = value.trim().trim('"', '\'')

    // ---------------------------------------------------------------- 引用

    private val CITATION_DEFINITION = Regex("""^\[\^([^\]]+)]:\s*(.+)$""", RegexOption.MULTILINE)
    private val CITATION_USAGE = Regex("""\[\^([^\]]+)]""")
    private val PAGE_NUMBER = Regex(""",\s*p\.?\s*(\d+)\b""")
    private val LINK = Regex("""(?<!!)\[([^\]]*)]\(([^)]+)\)""")

    fun citations(body: String): List<Citation> =
        CITATION_DEFINITION.findAll(body).map { match ->
            val marker = match.groupValues[1].trim()
            val raw = match.groupValues[2].trim()
            val (filename, page, note) = parseCitationTarget(raw)
            Citation(marker = marker, raw = raw, filename = filename, page = page, note = note)
        }.toList()

    /** 解析引用正文，等价于参考实现的 `parse_citation_filename`。 */
    fun parseCitationTarget(raw: String): Triple<String, Int?, String?> {
        var value = raw.trim().trim('*').trim()
        val linkMatch = Regex("""^\[([^\]]+)]\([^)]*\)(.*)$""").find(value)
        if (linkMatch != null) {
            value = linkMatch.groupValues[1] + linkMatch.groupValues[2]
        }
        val dashSplit = Regex("""\s+[-–—]\s+""").findAll(value).firstOrNull()
        val note = dashSplit?.let { value.substring(it.range.last + 1).trim() }
        if (dashSplit != null) value = value.substring(0, dashSplit.range.first).trim()

        val pageMatch = PAGE_NUMBER.find(value)
        return if (pageMatch != null) {
            val filename = value.substring(0, pageMatch.range.first).trim().removeTrailingComma()
            Triple(filename, pageMatch.groupValues[1].toIntOrNull(), note)
        } else {
            Triple(value.removeTrailingComma().trim(), null, note)
        }
    }

    /** 正文里是否真的用了这些脚注（用于 lint 的 "定义了但没引用"）。 */
    fun citationUsages(body: String): Set<String> {
        // 先去掉脚注定义行，否则 `[^1]: ...` 会被当成正文里的一次“引用使用”。
        val withoutDefinitions = CITATION_DEFINITION.replace(body, "")
        return CITATION_USAGE.findAll(withoutDefinitions)
            .map { it.groupValues[1].trim() }
            .toSet()
    }

    // ---------------------------------------------------------------- 跨页链接

    /** 等价于参考实现的 `parse_wiki_links`，返回已解析的 wiki 相对路径。 */
    fun links(body: String, currentDir: String): List<String> =
        LINK.findAll(body).mapNotNull { resolveLink(it.groupValues[2], currentDir) }.toList()

    fun resolveLink(hrefRaw: String, currentDir: String): String? {
        val href = hrefRaw.trim()
        if (href.isEmpty()) return null
        if (href.startsWith("http", ignoreCase = true) ||
            href.startsWith("#") ||
            href.startsWith("mailto:", ignoreCase = true) ||
            href.startsWith("data:", ignoreCase = true)
        ) return null
        if (Regex("""\.(png|jpg|jpeg|gif|webp|svg)$""", RegexOption.IGNORE_CASE).containsMatchIn(href)) return null

        val resolved = when {
            href.startsWith("/wiki/") -> href.removePrefix("/wiki/")
            href.startsWith("./") -> joinPath(currentDir, href.removePrefix("./"))
            href.startsWith("../") -> joinPath(currentDir, href)
            "/" !in href -> joinPath(currentDir, href)
            else -> href
        }
        return normalizePath(resolved).ifBlank { null }
    }

    /** 解析相对路径里的 `..`，结果不带前导 `/`。 */
    fun normalizePath(path: String): String {
        val parts = path.split('/')
        val stack = mutableListOf<String>()
        for (part in parts) {
            when (part) {
                "", "." -> Unit
                ".." -> if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
                else -> stack += part
            }
        }
        return stack.joinToString("/")
    }

    private fun joinPath(dir: String, relative: String): String =
        if (dir.isBlank()) relative else "$dir/$relative"

    private fun String.removeTrailingComma(): String = trim().trimEnd(',').trim()

    // ---------------------------------------------------------------- 整页

    fun parse(path: String, content: String): ParsedPage {
        val split = splitFrontmatter(content)
        val dir = path.substringBeforeLast('/', "")
        return ParsedPage(
            frontmatter = split.frontmatter,
            body = split.body,
            citations = citations(split.body),
            links = links(split.body, dir)
        )
    }

    // ---------------------------------------------------------------- lint 辅助

    private val H1_LINE = Regex("""^#\s+\S""", RegexOption.MULTILINE)
    private val TABLE_LINE = Regex("""^\|.*\|$""", RegexOption.MULTILINE)
    private val MERMAID_FENCE = Regex("""```mermaid""", RegexOption.IGNORE_CASE)
    private val SVG = Regex("""<svg""", RegexOption.IGNORE_CASE)
    private val MATH = Regex("""\$\$?[^$]+\$\$?""")

    /** 是否满足「每页至少一个可视化」的硬规范。 */
    fun hasVisual(body: String): Boolean =
        MERMAID_FENCE.containsMatchIn(body) ||
            TABLE_LINE.containsMatchIn(body) ||
            SVG.containsMatchIn(body) ||
            MATH.containsMatchIn(body)

    fun hasH1(body: String): Boolean = H1_LINE.containsMatchIn(body)

    /** 文档标题：frontmatter 缺失时退化为文件名去扩展名、连字符转空格。 */
    fun fallbackTitle(path: String): String =
        path.substringAfterLast('/').removeSuffix(".md").replace('-', ' ').replace('_', ' ')
}

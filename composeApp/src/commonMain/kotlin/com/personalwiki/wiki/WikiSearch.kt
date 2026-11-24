package com.personalwiki.wiki

/**
 * 移植自 llmwiki 的 `search` 工具：
 * - `scope=all|source|annotations` 决定搜索面；
 * - `annotatedOnly` 只看用户高亮/批注过的片段；
 * - 命中结果带 `[matched: note]` / `[matched: source+note]` / `[annotated]` 语义标签，
 *   让上层能区分「源文件说的」与「用户自己标注的」。
 *
 * 参考实现用 SQLite FTS5；移动端先用内存内的 substring 扫描，
 * 数据量到万级时再切到 SQLite FTS（接口不变，见 docs/features/llm-wiki.md）。
 */
object WikiSearch {

    private const val CHUNK_SIZE = 280
    private const val SNIPPET_RADIUS = 60

    fun search(
        pages: List<WikiPage>,
        sources: List<SourceDocument>,
        query: String,
        scope: SearchScope = SearchScope.All,
        annotatedOnly: Boolean = false
    ): List<SearchHit> {
        val needle = query.trim()
        if (needle.isEmpty()) return emptyList()
        val hits = mutableListOf<SearchHit>()

        if (scope != SearchScope.Annotations) {
            for (page in pages) {
                val text = buildString {
                    append(page.title).append('\n')
                    append(page.description).append('\n')
                    append(page.body)
                }
                val index = text.indexOf(needle, ignoreCase = true)
                if (index >= 0) {
                    hits += SearchHit(
                        id = page.path,
                        title = page.title.ifBlank { WikiMarkdown.fallbackTitle(page.path) },
                        path = page.path,
                        kind = SourceKind.Wiki,
                        snippet = snippet(text, index, needle.length),
                        matchKind = MatchKind.Source
                    )
                }
            }
        }

        if (scope != SearchScope.Source) {
            for (source in sources) {
                for (chunk in chunks(source.content)) {
                    val inSource = chunk.indexOf(needle, ignoreCase = true) >= 0
                    val inNote = source.annotationsText.contains(needle, ignoreCase = true)
                    if (annotatedOnly && !inNote) continue
                    if (!inSource && !inNote) continue
                    if (scope == SearchScope.Annotations && !inNote) continue

                    val matchKind = when {
                        inSource && inNote -> MatchKind.SourceAndNote
                        !inSource && inNote -> MatchKind.Note
                        hasAnnotationsNear(source, chunk) -> MatchKind.Annotated
                        else -> MatchKind.Source
                    }
                    val baseIndex = if (inSource) chunk.indexOf(needle, ignoreCase = true) else 0
                    val snippetSource = if (inSource) chunk else source.annotationsText
                    hits += SearchHit(
                        id = WikiGraph.sourceId(source.filename),
                        title = source.filename,
                        path = source.filename,
                        kind = SourceKind.Source,
                        snippet = snippet(snippetSource, baseIndex.coerceAtLeast(0), needle.length),
                        matchKind = matchKind
                    )
                    break
                }
            }
        }

        return hits.distinctBy { it.id }
    }

    private fun chunks(content: String): List<String> {
        if (content.length <= CHUNK_SIZE) return listOf(content)
        val result = mutableListOf<String>()
        var start = 0
        while (start < content.length) {
            val end = (start + CHUNK_SIZE).coerceAtMost(content.length)
            result += content.substring(start, end)
            start = end
        }
        return result
    }

    private fun snippet(text: String, index: Int, length: Int): String {
        val start = (index - SNIPPET_RADIUS).coerceAtLeast(0)
        val end = (index + length + SNIPPET_RADIUS).coerceAtMost(text.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < text.length) "…" else ""
        return prefix + text.substring(start, end).replace('\n', ' ').replace(Regex("""\s+"""), " ").trim() + suffix
    }

    /** 片段里是否出现批注标记（源正文里用 `==高亮==` 表示）。 */
    private fun hasAnnotationsNear(source: SourceDocument, chunk: String): Boolean =
        source.annotationsText.isNotBlank() && chunk.contains("==")
}

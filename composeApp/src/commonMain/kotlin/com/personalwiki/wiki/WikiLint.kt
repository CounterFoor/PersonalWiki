package com.personalwiki.wiki

/**
 * 参考实现 `lint` 工具的确定性部分：先跑机械检查，再人工做语义审查。
 * 移动端只移植机械检查，因为语义审查依赖 LLM。
 */
object WikiLint {

    private val DATE_PATTERN = Regex("""^\d{4}-\d{2}-\d{2}$""")

    fun run(pages: List<WikiPage>, sources: List<SourceDocument>, graph: WikiGraph): List<LintFinding> {
        val findings = mutableListOf<LintFinding>()
        val sourceById = sources.associateBy { WikiGraph.sourceId(it.filename) }

        for (page in pages) {
            if (!page.hasFrontmatter) {
                findings += LintFinding(
                    LintSeverity.Error, "frontmatter.missing", page.path,
                    "缺少 YAML frontmatter（title / description / date / tags 必填）"
                )
            }
            if (page.title.isBlank()) {
                findings += LintFinding(LintSeverity.Error, "frontmatter.title", page.path, "frontmatter 缺少 title")
            }
            if (page.description.isBlank()) {
                findings += LintFinding(
                    LintSeverity.Error, "frontmatter.description", page.path,
                    "frontmatter 缺少 description（图与搜索都会用到）"
                )
            }
            if (page.date.isBlank()) {
                findings += LintFinding(LintSeverity.Error, "frontmatter.date", page.path, "frontmatter 缺少 date")
            } else if (!DATE_PATTERN.matches(page.date)) {
                findings += LintFinding(
                    LintSeverity.Error, "frontmatter.date.format", page.path,
                    "date 必须是 YYYY-MM-DD，当前是「${page.date}」"
                )
            }
            if (page.tags.size < 2) {
                findings += LintFinding(
                    LintSeverity.Warn, "frontmatter.tags", page.path,
                    "tags 建议至少 2 个，当前 ${page.tags.size} 个"
                )
            }
            if (WikiMarkdown.hasH1(page.body)) {
                findings += LintFinding(
                    LintSeverity.Warn, "markdown.h1", page.path,
                    "页面标题由 UI 渲染，正文不应再写 H1"
                )
            }
            if (!WikiMarkdown.hasVisual(page.body)) {
                findings += LintFinding(
                    LintSeverity.Warn, "visual.missing", page.path,
                    "每页至少需要一个可视化（mermaid / 表格 / SVG / KaTeX）"
                )
            }
        }

        for (dangling in graph.dangling) {
            findings += when (dangling.type) {
                ReferenceType.Citation -> LintFinding(
                    LintSeverity.Error, "citation.dangling", dangling.sourceId,
                    "脚注引用了不存在的源文件「${dangling.target}」"
                )
                ReferenceType.CrossRef -> LintFinding(
                    LintSeverity.Error, "link.dangling", dangling.sourceId,
                    "跨页链接指向不存在的页面「${dangling.target}」"
                )
            }
        }

        for (orphan in WikiGraphBuilder.orphans(graph)) {
            findings += LintFinding(
                LintSeverity.Warn, "page.orphan", orphan.id,
                "页面没有被任何其他页链接，建议从总览或相关页接入"
            )
        }

        for (uncited in WikiGraphBuilder.uncitedSources(graph)) {
            findings += LintFinding(
                LintSeverity.Warn, "source.uncited", uncited.path,
                "源文件未被任何页面脚注引用"
            )
        }

        // 页面引用了一个「比它自己更新」的源 → 可能已过期。
        val outdatedEdges = graph.edges.filter { it.type == ReferenceType.Citation }
        for (edge in outdatedEdges) {
            val page = pages.firstOrNull { it.path == edge.sourceId } ?: continue
            val source = sourceById[edge.targetId] ?: continue
            if (source.updatedAt > page.updatedAt) {
                findings += LintFinding(
                    LintSeverity.Warn, "page.stale", page.path,
                    "引用的「${source.filename}」比本页更新，可能已过期"
                )
            }
        }

        return findings.distinct()
    }

    fun errors(findings: List<LintFinding>): List<LintFinding> = findings.filter { it.isError }

    fun warnings(findings: List<LintFinding>): List<LintFinding> = findings.filterNot { it.isError }
}

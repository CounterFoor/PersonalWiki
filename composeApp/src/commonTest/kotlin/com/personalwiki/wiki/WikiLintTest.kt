package com.personalwiki.wiki

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WikiLintTest {

    private val pages = SampleWiki.pages()
    private val sources = SampleWiki.sources()
    private val graph = WikiGraphBuilder.build(pages, sources)

    @Test
    fun sampleWikiHasNoErrors() {
        val findings = WikiLint.run(pages, sources, graph)
        assertTrue(findings.none { it.isError }, "示例维基不应有 error：$findings")
    }

    @Test
    fun reportsUncitedSourceAsWarning() {
        val findings = WikiLint.run(pages, sources, graph)
        val uncited = findings.filter { it.code == "source.uncited" }
        assertEquals(1, uncited.size)
        assertEquals(LintSeverity.Warn, uncited.single().severity)
    }

    @Test
    fun missingFrontmatterIsError() {
        val page = WikiPage(
            path = "concepts/no-frontmatter.md",
            title = "",
            description = "",
            date = "",
            tags = emptyList(),
            body = "只有正文，没有元数据",
            updatedAt = 1L,
            hasFrontmatter = false
        )
        val findings = WikiLint.run(listOf(page), emptyList(), WikiGraphBuilder.build(listOf(page), emptyList()))
        assertTrue(findings.any { it.code == "frontmatter.missing" && it.isError })
        assertTrue(findings.any { it.code == "frontmatter.title" && it.isError })
    }

    @Test
    fun danglingCitationIsError() {
        val page = WikiPage(
            path = "concepts/bad.md",
            title = "Bad",
            description = "dangling citation page",
            date = "2026-01-01",
            tags = listOf("a", "b"),
            body = "看这里[^1]\n\n[^1]: missing.pdf, p.1",
            updatedAt = 1L
        )
        val findings = WikiLint.run(listOf(page), emptyList(), WikiGraphBuilder.build(listOf(page), emptyList()))
        assertEquals(1, findings.count { it.code == "citation.dangling" && it.isError })
    }

    @Test
    fun warnsAboutMissingVisualAndH1() {
        val page = WikiPage(
            path = "concepts/plain.md",
            title = "Plain",
            description = "no visual",
            date = "2026-01-01",
            tags = listOf("a", "b"),
            body = "# Heading\n纯文字段落",
            updatedAt = 1L
        )
        val findings = WikiLint.run(listOf(page), emptyList(), WikiGraphBuilder.build(listOf(page), emptyList()))
        assertTrue(findings.any { it.code == "visual.missing" })
        assertTrue(findings.any { it.code == "markdown.h1" })
    }

    @Test
    fun warningsAndErrorsAreSplit() {
        val page = WikiPage(
            path = "concepts/bad-date.md",
            title = "Bad date",
            description = "invalid date format",
            date = "2026/01/01",
            tags = listOf("a"),
            body = "表格\n\n| a | b |\n| --- | --- |\n| 1 | 2 |",
            updatedAt = 1L
        )
        val findings = WikiLint.run(listOf(page), emptyList(), WikiGraphBuilder.build(listOf(page), emptyList()))
        assertTrue(WikiLint.errors(findings).any { it.code == "frontmatter.date.format" })
        assertTrue(WikiLint.warnings(findings).any { it.code == "frontmatter.tags" })
    }
}

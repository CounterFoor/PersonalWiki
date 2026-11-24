package com.personalwiki.wiki

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WikiMarkdownTest {

    @Test
    fun parsesInlineFrontmatter() {
        val parsed = WikiMarkdown.splitFrontmatter(
            """
            ---
            title: KV Cache
            description: Memory optimization
            date: 2025-03-15
            tags: [inference, memory]
            ---
            Body line
            """.trimIndent()
        )
        val frontmatter = parsed.frontmatter
        assertEquals("KV Cache", frontmatter?.title)
        assertEquals("Memory optimization", frontmatter?.description)
        assertEquals("2025-03-15", frontmatter?.date)
        assertEquals(listOf("inference", "memory"), frontmatter?.tags)
        assertEquals("Body line", parsed.body.trim())
    }

    @Test
    fun parsesBlockTagsAndQuotedValues() {
        val header = """
            title: "Quoted Title"
            description: 'Quoted description'
            date: 2026-01-02
            tags:
              - alpha
              - beta
        """.trimIndent()
        val frontmatter = WikiMarkdown.parseFrontmatterBlock(header)
        assertEquals("Quoted Title", frontmatter.title)
        assertEquals("Quoted description", frontmatter.description)
        assertEquals(listOf("alpha", "beta"), frontmatter.tags)
        assertTrue(frontmatter.missingFields.isEmpty())
    }

    @Test
    fun reportsMissingFrontmatter() {
        val parsed = WikiMarkdown.splitFrontmatter("# just a heading\ncontent")
        assertNull(parsed.frontmatter)
        assertEquals("# just a heading\ncontent", parsed.body)
    }

    @Test
    fun parsesCitationFilenameAndPage() {
        val (filename, page, note) = WikiMarkdown.parseCitationTarget("attention-paper.pdf, p.3")
        assertEquals("attention-paper.pdf", filename)
        assertEquals(3, page)
        assertNull(note)
    }

    @Test
    fun parsesCitationWithRangeNoteAndEmphasis() {
        val (filename, page, note) = WikiMarkdown.parseCitationTarget("**scaling-laws.pdf, p.12** - 关于缩放")
        assertEquals("scaling-laws.pdf", filename)
        assertEquals(12, page)
        assertEquals("关于缩放", note)
    }

    @Test
    fun extractsCitationsFromBody() {
        val body = """
            结论一[^1]，结论二[^2]。

            [^1]: kotlin-multiplatform.pdf, p.3
            [^2]: compose-multiplatform.pdf
        """.trimIndent()
        val citations = WikiMarkdown.citations(body)
        assertEquals(2, citations.size)
        assertEquals("kotlin-multiplatform.pdf", citations[0].filename)
        assertEquals(3, citations[0].page)
        assertNull(citations[1].page)
        assertEquals(setOf("1", "2"), WikiMarkdown.citationUsages(body))
    }

    @Test
    fun resolvesWikiLinks() {
        assertEquals("concepts/kmp.md", WikiMarkdown.resolveLink("concepts/kmp.md", ""))
        assertEquals("concepts/kmp.md", WikiMarkdown.resolveLink("kmp.md", "concepts"))
        assertEquals("concepts/kmp.md", WikiMarkdown.resolveLink("../concepts/kmp.md", "entities"))
        assertEquals("concepts/kmp.md", WikiMarkdown.resolveLink("/wiki/concepts/kmp.md", ""))
        assertNull(WikiMarkdown.resolveLink("https://example.com", ""))
        assertNull(WikiMarkdown.resolveLink("diagram.svg", ""))
    }

    @Test
    fun detectsVisualsAndH1() {
        assertTrue(WikiMarkdown.hasVisual("```mermaid\ngraph LR\n A-->B\n```"))
        assertTrue(WikiMarkdown.hasVisual("| a | b |\n| --- | --- |\n| 1 | 2 |"))
        assertTrue(WikiMarkdown.hasVisual("formula \$x^2\$"))
        assertTrue(WikiMarkdown.hasH1("# Title\nbody"))
        assertTrue(!WikiMarkdown.hasH1("## Section\nbody"))
    }
}

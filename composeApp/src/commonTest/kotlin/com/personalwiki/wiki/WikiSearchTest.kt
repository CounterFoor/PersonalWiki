package com.personalwiki.wiki

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WikiSearchTest {

    private val pages = SampleWiki.pages()
    private val sources = SampleWiki.sources()

    @Test
    fun searchesPagesAndSources() {
        val hits = WikiSearch.search(pages, sources, "Compose")
        assertTrue(hits.any { it.kind == SourceKind.Wiki })
        assertTrue(hits.any { it.kind == SourceKind.Source })
    }

    @Test
    fun sourceScopeExcludesAnnotationOnlyMatches() {
        val hits = WikiSearch.search(pages, sources, "核心价值", scope = SearchScope.Source)
        assertTrue(hits.none { it.kind == SourceKind.Source })
    }

    @Test
    fun annotationScopeFindsUserNotes() {
        val hits = WikiSearch.search(pages, sources, "核心价值", scope = SearchScope.Annotations)
        val hit = hits.single()
        assertEquals(SourceKind.Source, hit.kind)
        assertEquals(MatchKind.Note, hit.matchKind)
        assertEquals("kotlin-multiplatform.pdf", hit.title)
    }

    @Test
    fun annotatedOnlyKeepsHighlightedChunks() {
        val hits = WikiSearch.search(pages, sources, "共享业务逻辑", annotatedOnly = true)
        val hit = hits.first { it.kind == SourceKind.Source }
        assertTrue(hit.matchKind == MatchKind.SourceAndNote || hit.matchKind == MatchKind.Note)
    }

    @Test
    fun blankQueryReturnsNothing() {
        assertTrue(WikiSearch.search(pages, sources, "   ").isEmpty())
    }

    @Test
    fun hitSnippetContainsQuery() {
        val hits = WikiSearch.search(pages, sources, "Kotlin")
        assertTrue(hits.isNotEmpty())
        assertTrue(hits.first().snippet.contains("Kotlin", ignoreCase = true))
    }
}

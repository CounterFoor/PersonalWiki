package com.personalwiki.wiki

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WikiSearchTest {

    private val pages = SampleWiki.pages()
    private val sources = SampleWiki.sources()

    @Test
    fun searchesPagesAndSources() {
        val hits = WikiSearch.search(pages, sources, "PARA")
        assertTrue(hits.any { it.kind == SourceKind.Wiki })
        assertTrue(hits.any { it.kind == SourceKind.Source })
    }

    @Test
    fun sourceScopeExcludesAnnotationOnlyMatches() {
        val hits = WikiSearch.search(pages, sources, "收件箱", scope = SearchScope.Source)
        assertTrue(hits.none { it.kind == SourceKind.Source })
    }

    @Test
    fun annotationScopeFindsUserNotes() {
        val hits = WikiSearch.search(pages, sources, "该放哪", scope = SearchScope.Annotations)
        val hit = hits.single()
        assertEquals(SourceKind.Source, hit.kind)
        assertEquals(MatchKind.Note, hit.matchKind)
        assertEquals("building-a-second-brain.pdf", hit.title)
    }

    @Test
    fun annotatedOnlyKeepsHighlightedChunks() {
        val hits = WikiSearch.search(pages, sources, "收件箱", annotatedOnly = true)
        val hit = hits.first { it.kind == SourceKind.Source }
        assertTrue(hit.matchKind == MatchKind.SourceAndNote || hit.matchKind == MatchKind.Note)
    }

    @Test
    fun blankQueryReturnsNothing() {
        assertTrue(WikiSearch.search(pages, sources, "   ").isEmpty())
    }

    @Test
    fun hitSnippetContainsQuery() {
        val hits = WikiSearch.search(pages, sources, "PARA")
        assertTrue(hits.isNotEmpty())
        assertTrue(hits.first().snippet.contains("PARA", ignoreCase = true))
    }
}

package com.personalwiki.wiki

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WikiGraphBuilderTest {

    private val pages = SampleWiki.pages()
    private val sources = SampleWiki.sources()
    private val graph = WikiGraphBuilder.build(pages, sources)

    @Test
    fun buildsNodesForPagesAndSources() {
        assertEquals(pages.size + sources.size, graph.nodes.size)
        assertTrue(graph.nodes.any { it.sourceKind == SourceKind.Wiki && it.pageKind == PageKind.Overview })
        assertTrue(graph.nodes.any { it.sourceKind == SourceKind.Source })
    }

    @Test
    fun buildsCitationAndCrossReferenceEdges() {
        val citations = graph.edges.filter { it.type == ReferenceType.Citation }
        val crossRefs = graph.edges.filter { it.type == ReferenceType.CrossRef }
        assertEquals(7, citations.size)
        assertEquals(10, crossRefs.size)
        assertTrue(graph.dangling.isEmpty(), "示例维基不应该有悬空引用：${graph.dangling}")
    }

    @Test
    fun citationEdgeKeepsPageNumber() {
        val edge = graph.edges.first {
            it.sourceId == "overview.md" && it.targetId == WikiGraph.sourceId("kotlin-multiplatform.pdf")
        }
        assertEquals(ReferenceType.Citation, edge.type)
        assertEquals(3, edge.page)
    }

    @Test
    fun reportsBacklinks() {
        val backlinks = graph.backlinks(WikiGraph.sourceId("kotlin-multiplatform.pdf"))
        assertEquals(4, backlinks.size)
        assertTrue(backlinks.all { it.type == ReferenceType.Citation })
    }

    @Test
    fun detectsDanglingCitation() {
        val broken = WikiPage(
            path = "concepts/broken.md",
            title = "Broken",
            description = "dangling citation",
            date = "2026-01-01",
            tags = listOf("test", "lint"),
            body = "引用不存在的源[^1]\n\n[^1]: missing.pdf, p.9",
            updatedAt = 1L
        )
        val result = WikiGraphBuilder.build(pages + broken, sources)
        assertEquals(1, result.dangling.count { it.type == ReferenceType.Citation && it.target == "missing.pdf" })
    }

    @Test
    fun detectsDanglingCrossLink() {
        val broken = WikiPage(
            path = "concepts/broken-link.md",
            title = "Broken link",
            description = "dangling link",
            date = "2026-01-01",
            tags = listOf("test", "lint"),
            body = "见 [不存在的页](concepts/nope.md)",
            updatedAt = 1L
        )
        val result = WikiGraphBuilder.build(pages - pages.first { it.path == "concepts/kmp.md" } + broken, sources)
        assertTrue(result.dangling.any { it.type == ReferenceType.CrossRef && it.target.contains("nope") })
    }

    @Test
    fun findsOrphansAndUncitedSources() {
        assertTrue(WikiGraphBuilder.orphans(graph).isEmpty())
        val uncited = WikiGraphBuilder.uncitedSources(graph)
        assertEquals(listOf("src:legacy-notes.txt"), uncited.map { it.id })
    }

    @Test
    fun impactSurfaceIncludesTwoHops() {
        val impacted = WikiGraphBuilder.impactSurface(graph, WikiGraph.sourceId("compose-multiplatform.pdf"))
        // 直接引用者：overview.md / concepts/compose-multiplatform.md
        assertTrue(impacted.any { it.id == "overview.md" })
        assertTrue(impacted.any { it.id == "concepts/compose-multiplatform.md" })
    }
}

package com.personalwiki.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.personalwiki.db.PersonalWikiDb
import com.personalwiki.wiki.PageKind
import com.personalwiki.wiki.ReferenceType
import com.personalwiki.wiki.SearchScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SqlDelightWikiRepositoryTest {

    private fun newRepository(): SqlDelightWikiRepository {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        PersonalWikiDb.Schema.create(driver)
        return SqlDelightWikiRepository(driver)
    }

    @Test
    fun seedsSampleWiki() = runTest {
        val repository = newRepository()

        val pages = repository.observePages().first()
        val sources = repository.observeSources().first()
        val graph = repository.observeGraph().first()

        assertEquals(6, pages.size)
        assertEquals(3, sources.size)
        assertEquals(17, graph.edges.size)
        assertEquals(7, graph.edges.count { it.type == ReferenceType.Citation })
        assertTrue(graph.dangling.isEmpty())
    }

    @Test
    fun writePagePersistsAndBuildsEdges() = runTest {
        val repository = newRepository()

        repository.writePage(
            path = "concepts/new-page.md",
            content = """
                ---
                title: 新页面
                description: 验证写入
                date: 2026-03-01
                tags: [test, write]
                ---
                引用源[^1]，并链接到 [KMP](concepts/kmp.md)。

                | 列 | 值 |
                | --- | --- |
                | a | 1 |

                [^1]: kotlin-multiplatform.pdf, p.2
            """.trimIndent()
        )

        val page = assertNotNull(repository.getPage("concepts/new-page.md"))
        assertEquals("新页面", page.title)
        assertEquals(PageKind.Concept, page.kind)

        val graph = repository.observeGraph().first()
        val outgoing = graph.forwardLinks("concepts/new-page.md")
        assertTrue(outgoing.any { it.type == ReferenceType.Citation && it.targetId.contains("kotlin-multiplatform") })
        assertTrue(outgoing.any { it.type == ReferenceType.CrossRef && it.targetId == "concepts/kmp.md" })
    }

    @Test
    fun deletePageRemovesEdges() = runTest {
        val repository = newRepository()

        repository.deletePage("concepts/kmp.md")

        assertNull(repository.getPage("concepts/kmp.md"))
        val graph = repository.observeGraph().first()
        assertTrue(graph.edges.none { it.sourceId == "concepts/kmp.md" })
        assertTrue(graph.edges.none { it.targetId == "concepts/kmp.md" })
        // 删页后原本指向它的链接会变成悬空，lint 必须能报出来
        assertTrue(repository.lint().any { it.isError })
    }

    @Test
    fun searchFindsPagesAndSources() = runTest {
        val repository = newRepository()

        val hits = repository.search("Compose", SearchScope.All, annotatedOnly = false)
        assertTrue(hits.any { it.path == "concepts/compose-multiplatform.md" })
        assertTrue(hits.any { it.title == "compose-multiplatform.pdf" })
    }
}

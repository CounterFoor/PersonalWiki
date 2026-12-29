package com.asd.plume.data

import app.cash.sqldelight.db.SqlDriver
import com.asd.plume.db.PlumeDb
import com.asd.plume.db.Wiki_page
import com.asd.plume.db.Wiki_source
import com.asd.plume.platform.nowMillis
import com.asd.plume.wiki.InMemoryWikiRepository
import com.asd.plume.wiki.LintFinding
import com.asd.plume.wiki.PageKind
import com.asd.plume.wiki.ReferenceEdge
import com.asd.plume.wiki.ReferenceType
import com.asd.plume.wiki.SampleWiki
import com.asd.plume.wiki.SearchHit
import com.asd.plume.wiki.SearchScope
import com.asd.plume.wiki.SourceDocument
import com.asd.plume.wiki.WikiGraph
import com.asd.plume.wiki.WikiGraphBuilder
import com.asd.plume.wiki.WikiLint
import com.asd.plume.wiki.WikiMarkdown
import com.asd.plume.wiki.WikiPage
import com.asd.plume.wiki.WikiRepository
import com.asd.plume.wiki.WikiSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * SQLDelight 版维基仓库：页面与源文件落库，引用边在每次写入后重建。
 *
 * 与参考实现一致：正文是事实源，边是可重建的派生数据；
 * 因为移动端数据量小，这里用「全量重建边」换实现的简单与正确（写入是低频操作）。
 */
class SqlDelightWikiRepository(private val driver: SqlDriver) : WikiRepository {

    private val db = PlumeDb(driver)
    private val queries = db.wikiQueries

    private val pagesFlow = MutableStateFlow<List<WikiPage>>(emptyList())
    private val sourcesFlow = MutableStateFlow<List<SourceDocument>>(emptyList())
    private val graphFlow = MutableStateFlow(WikiGraph())

    init {
        seedIfEmpty()
        reload()
    }

    override fun observePages(): StateFlow<List<WikiPage>> = pagesFlow.asStateFlow()

    override fun observeSources(): StateFlow<List<SourceDocument>> = sourcesFlow.asStateFlow()

    override fun observeGraph(): StateFlow<WikiGraph> = graphFlow.asStateFlow()

    override suspend fun getPage(path: String): WikiPage? = withContext(Dispatchers.Default) {
        queries.selectPageByPath(path).executeAsOneOrNull()?.toDomain()
    }

    override suspend fun writePage(path: String, content: String) = withContext(Dispatchers.Default) {
        val parsed = WikiMarkdown.parse(path, content)
        val frontmatter = parsed.frontmatter
        // 正文编辑不应丢掉页面的话题归属：话题是本地元数据，不在 markdown 里。
        val existingTopicId = queries.selectPageByPath(path).executeAsOneOrNull()?.toDomain()?.topicId
        val page = WikiPage(
            path = path,
            title = frontmatter?.title?.ifBlank { null } ?: WikiMarkdown.fallbackTitle(path),
            description = frontmatter?.description.orEmpty(),
            date = frontmatter?.date.orEmpty(),
            tags = frontmatter?.tags.orEmpty(),
            body = parsed.body,
            updatedAt = nowMillis(),
            hasFrontmatter = frontmatter != null,
            topicId = existingTopicId
        )
        persistPage(page)
        reload()
    }

    override suspend fun upsertPage(page: WikiPage) = withContext(Dispatchers.Default) {
        persistPage(page)
        reload()
    }

    override suspend fun setPageTopic(path: String, topicId: String?) = withContext(Dispatchers.Default) {
        queries.updatePageTopic(topicId, path)
        reload()
    }

    override suspend fun deletePage(path: String) = withContext(Dispatchers.Default) {
        queries.deleteEdgesFrom(path)
        queries.deletePage(path)
        reload()
    }

    override suspend fun upsertSource(source: SourceDocument) = withContext(Dispatchers.Default) {
        queries.upsertSource(
            id = source.id,
            filename = source.filename,
            file_type = source.fileType,
            page_count = source.pageCount.toLong(),
            content = source.content,
            annotations_text = source.annotationsText,
            tags = source.tags.joinToString(TAG_SEPARATOR),
            updated_at = source.updatedAt
        )
        reload()
    }

    override suspend fun deleteSource(id: String) = withContext(Dispatchers.Default) {
        queries.deleteSource(id)
        reload()
    }

    override fun lint(): List<LintFinding> =
        WikiLint.run(pagesFlow.value, sourcesFlow.value, graphFlow.value)

    override fun search(query: String, scope: SearchScope, annotatedOnly: Boolean): List<SearchHit> =
        WikiSearch.search(pagesFlow.value, sourcesFlow.value, query, scope, annotatedOnly)

    // ------------------------------------------------------------------ 内部

    private fun persistPage(page: WikiPage) {
        queries.upsertPage(
            path = page.path,
            title = page.title,
            description = page.description,
            page_date = page.date,
            tags = page.tags.joinToString(TAG_SEPARATOR),
            body = page.body,
            updated_at = page.updatedAt,
            has_frontmatter = if (page.hasFrontmatter) 1L else 0L,
            topic_id = page.topicId
        )
    }

    private fun reload() {
        val pages = queries.selectAllPages().executeAsList().map { it.toDomain() }
        val sources = queries.selectAllSources().executeAsList().map { it.toDomain() }
        pagesFlow.value = pages
        sourcesFlow.value = sources

        val graph = WikiGraphBuilder.build(pages, sources)
        graphFlow.value = graph
        rebuildEdges(graph)
    }

    private fun rebuildEdges(graph: WikiGraph) {
        queries.deleteAllEdges()
        for (edge in graph.edges) {
            queries.insertEdge(
                source_id = edge.sourceId,
                target_id = edge.targetId,
                ref_type = edge.type.name,
                page_no = edge.page?.toLong(),
                label = edge.label
            )
        }
    }

    private fun seedIfEmpty() {
        if (queries.countPages().executeAsOne() > 0L) return
        for (page in SampleWiki.pages()) persistPage(page)
        for (source in SampleWiki.sources()) {
            queries.upsertSource(
                id = source.id,
                filename = source.filename,
                file_type = source.fileType,
                page_count = source.pageCount.toLong(),
                content = source.content,
                annotations_text = source.annotationsText,
                tags = source.tags.joinToString(TAG_SEPARATOR),
                updated_at = source.updatedAt
            )
        }
    }

    private fun Wiki_page.toDomain(): WikiPage = WikiPage(
        path = path,
        title = title,
        description = description,
        date = page_date,
        tags = splitTags(tags),
        body = body,
        updatedAt = updated_at,
        hasFrontmatter = has_frontmatter != 0L,
        topicId = topic_id
    )

    private fun Wiki_source.toDomain(): SourceDocument = SourceDocument(
        id = id,
        filename = filename,
        fileType = file_type,
        pageCount = page_count.toInt(),
        content = content,
        annotationsText = annotations_text,
        tags = splitTags(tags),
        updatedAt = updated_at
    )

    private fun splitTags(raw: String): List<String> =
        raw.split(TAG_SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }

    private companion object {
        const val TAG_SEPARATOR = "\n"
    }
}

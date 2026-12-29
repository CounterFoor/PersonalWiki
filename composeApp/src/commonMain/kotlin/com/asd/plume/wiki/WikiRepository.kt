package com.asd.plume.wiki

import com.asd.plume.platform.nowMillis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * 维基仓库：页面、源文件、派生出来的引用图。
 *
 * 与 llmwiki 一致，「文件正文是事实源」——图、lint、搜索全部由正文推导，
 * 所以任何实现只需要可靠地存正文，派生结果可以随时重算。
 */
interface WikiRepository {
    fun observePages(): StateFlow<List<WikiPage>>
    fun observeSources(): StateFlow<List<SourceDocument>>
    fun observeGraph(): StateFlow<WikiGraph>

    suspend fun getPage(path: String): WikiPage?

    /** 写入 markdown 原文；frontmatter 会被解析出来，正文单独存放。 */
    suspend fun writePage(path: String, content: String)

    suspend fun upsertPage(page: WikiPage)

    /** 只改话题归属，不动正文（话题是本地元数据，不写进 markdown）。 */
    suspend fun setPageTopic(path: String, topicId: String?)

    suspend fun deletePage(path: String)

    suspend fun upsertSource(source: SourceDocument)

    suspend fun deleteSource(id: String)

    fun lint(): List<LintFinding>

    fun search(
        query: String,
        scope: SearchScope = SearchScope.All,
        annotatedOnly: Boolean = false
    ): List<SearchHit>
}

/** 内存实现：Compose 预览与鸿蒙构建（SQLDelight 无 ohos 产物）使用。 */
class InMemoryWikiRepository(
    initialPages: List<WikiPage> = SampleWiki.pages(),
    initialSources: List<SourceDocument> = SampleWiki.sources()
) : WikiRepository {

    private val pagesFlow = MutableStateFlow(initialPages.sortedBy { it.path })
    private val sourcesFlow = MutableStateFlow(initialSources.sortedBy { it.filename })
    private val graphFlow = MutableStateFlow(
        WikiGraphBuilder.build(pagesFlow.value, sourcesFlow.value)
    )

    override fun observePages(): StateFlow<List<WikiPage>> = pagesFlow.asStateFlow()

    override fun observeSources(): StateFlow<List<SourceDocument>> = sourcesFlow.asStateFlow()

    override fun observeGraph(): StateFlow<WikiGraph> = graphFlow.asStateFlow()

    override suspend fun getPage(path: String): WikiPage? =
        pagesFlow.value.firstOrNull { it.path == path }

    override suspend fun writePage(path: String, content: String) {
        val parsed = WikiMarkdown.parse(path, content)
        val frontmatter = parsed.frontmatter
        // 正文编辑不应丢掉页面的话题归属：话题是本地元数据，不在 markdown 里。
        val existingTopicId = pagesFlow.value.firstOrNull { it.path == path }?.topicId
        upsertPage(
            WikiPage(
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
        )
    }

    override suspend fun upsertPage(page: WikiPage) = withContext(Dispatchers.Default) {
        pagesFlow.value = (pagesFlow.value.filterNot { it.path == page.path } + page).sortedBy { it.path }
        refreshGraph()
    }

    override suspend fun setPageTopic(path: String, topicId: String?) = withContext(Dispatchers.Default) {
        pagesFlow.value = pagesFlow.value.map { if (it.path == path) it.copy(topicId = topicId) else it }
    }

    override suspend fun deletePage(path: String) = withContext(Dispatchers.Default) {
        pagesFlow.value = pagesFlow.value.filterNot { it.path == path }
        refreshGraph()
    }

    override suspend fun upsertSource(source: SourceDocument) = withContext(Dispatchers.Default) {
        sourcesFlow.value = (sourcesFlow.value.filterNot { it.id == source.id } + source)
            .sortedBy { it.filename }
        refreshGraph()
    }

    override suspend fun deleteSource(id: String) = withContext(Dispatchers.Default) {
        sourcesFlow.value = sourcesFlow.value.filterNot { it.id == id }
        refreshGraph()
    }

    override fun lint(): List<LintFinding> =
        WikiLint.run(pagesFlow.value, sourcesFlow.value, graphFlow.value)

    override fun search(query: String, scope: SearchScope, annotatedOnly: Boolean): List<SearchHit> =
        WikiSearch.search(pagesFlow.value, sourcesFlow.value, query, scope, annotatedOnly)

    private fun refreshGraph() {
        graphFlow.value = WikiGraphBuilder.build(pagesFlow.value, sourcesFlow.value)
    }
}

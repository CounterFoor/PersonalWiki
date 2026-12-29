package com.asd.plume.data

import com.asd.plume.di.AppContainer
import com.asd.plume.di.DefaultAppContainer
import com.asd.plume.cloud.InMemoryCloudStateStore
import com.asd.plume.cloud.OhosFileCloudStateStore
import com.asd.plume.cloud.createPlatformCloudTransport
import com.asd.plume.domain.Note
import com.asd.plume.domain.NoteRepository
import com.asd.plume.domain.Topic
import com.asd.plume.domain.TopicRepository
import com.asd.plume.platform.OhosAccountService
import com.asd.plume.platform.OhosShareService
import com.asd.plume.platform.nowMillis
import com.asd.plume.platform.ohosAccountService
import com.asd.plume.settings.AppSettings
import com.asd.plume.wiki.SampleWiki
import com.asd.plume.wiki.SourceDocument
import com.asd.plume.wiki.WikiGraph
import com.asd.plume.wiki.WikiGraphBuilder
import com.asd.plume.wiki.WikiPage
import com.asd.plume.wiki.WikiRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * 鸿蒙侧装配：数据落在应用沙箱的文件里，卸载应用即清除。
 *
 * 与 Android/iOS/Desktop 的 SQLDelight 实现保持同一批接口，所以 UI 代码零改动；
 * 只是存储引擎换成了「记录文件 + 每类一张表」的极简方案。
 */
fun createOhosAppContainer(): AppContainer {
    val account = OhosAccountService()
    ohosAccountService = account
    OhosStorage.ensureDir()
    val cloudStateStore = if (OhosStorage.isReady) {
        OhosFileCloudStateStore("${OhosStorage.rootDir}/cloud-sync.json")
    } else {
        // 沙箱目录尚未由 ArkTS 注入时退回内存，避免同步状态写到沙箱之外。
        InMemoryCloudStateStore()
    }
    return DefaultAppContainer(
        noteRepository = FileNoteRepository(),
        wikiRepository = FileWikiRepository(),
        topicRepository = FileTopicRepository(),
        settings = AppSettings(),
        shareService = OhosShareService(),
        accountService = account,
        cloudTransport = createPlatformCloudTransport(),
        cloudStateStore = cloudStateStore
    )
}

private const val NOTES_FILE = "notes.rec"
private const val TOPICS_FILE = "topics.rec"
private const val PAGES_FILE = "wiki-pages.rec"
private const val SOURCES_FILE = "wiki-sources.rec"

// ---------------------------------------------------------------- 笔记

class FileNoteRepository(
    initialNotes: List<Note>? = null
) : NoteRepository {

    private val notes = MutableStateFlow(load(initialNotes))

    override fun observeNotes(): Flow<List<Note>> = notes.asStateFlow()

    override suspend fun get(id: String): Note? = notes.value.firstOrNull { it.id == id }

    override suspend fun upsert(note: Note) {
        notes.update { current ->
            (current.filterNot { it.id == note.id } + note).sortedByDescending { it.updatedAt }
        }
        persist()
    }

    override suspend fun delete(id: String) {
        notes.update { current -> current.filterNot { it.id == id } }
        persist()
    }

    private fun persist() {
        val rows = notes.value.map { note ->
            listOf(note.id, note.title, note.content, note.updatedAt.toString(),
                note.tags.joinToString(","))
        }
        OhosStorage.write(NOTES_FILE, Records.encode(rows))
    }

    private fun load(seed: List<Note>?): List<Note> {
        val rows = Records.decode(OhosStorage.read(NOTES_FILE))
        if (rows.isEmpty()) {
            val initial = (seed ?: SampleNotes).sortedByDescending { it.updatedAt }
            if (seed != null) {
                notesSeed(initial)
            }
            return initial
        }
        return rows.mapNotNull { row ->
            if (row.size < 5) return@mapNotNull null
            Note(
                id = row[0],
                title = row[1],
                content = row[2],
                updatedAt = row[3].toLongOrNull() ?: 0L,
                tags = row[4].split(",").filter { it.isNotBlank() }
            )
        }.sortedByDescending { it.updatedAt }
    }

    private fun notesSeed(initial: List<Note>) {
        val rows = initial.map { note ->
            listOf(note.id, note.title, note.content, note.updatedAt.toString(),
                note.tags.joinToString(","))
        }
        OhosStorage.write(NOTES_FILE, Records.encode(rows))
    }
}

// ---------------------------------------------------------------- 话题

class FileTopicRepository : TopicRepository {

    private val topics = MutableStateFlow(load())

    override fun observeTopics(): Flow<List<Topic>> = topics.asStateFlow()

    override suspend fun ensure(name: String, description: String): Topic = withContext(Dispatchers.Default) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "知识网络名不能为空" }
        topics.value.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }?.let { return@withContext it }
        val created = nowMillis()
        val topic = Topic(id = "topic-$created", name = trimmed, description = description.trim(), createdAt = created)
        topics.update { (it + topic).sortedBy { item -> item.name } }
        persist()
        topic
    }

    override suspend fun rename(id: String, name: String) = withContext(Dispatchers.Default) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return@withContext
        topics.update { list -> list.map { if (it.id == id) it.copy(name = trimmed) else it } }
        persist()
    }

    override suspend fun delete(id: String) = withContext(Dispatchers.Default) {
        topics.update { list -> list.filterNot { it.id == id } }
        persist()
    }

    override suspend fun markUsed(id: String) = withContext(Dispatchers.Default) {
        val now = nowMillis()
        topics.update { list -> list.map { if (it.id == id) it.copy(lastUsedAt = now) else it } }
        persist()
    }

    override suspend fun upsert(topic: Topic) = withContext(Dispatchers.Default) {
        // 以传入记录为准整体覆盖：同 id 替换；不同 id 但同名的旧记录移除（与内存实现一致）。
        topics.update { list ->
            val others = list.filter { it.id != topic.id && !it.name.equals(topic.name, ignoreCase = true) }
            (others + topic).sortedBy { item -> item.name }
        }
        persist()
    }

    private fun persist() {
        val rows = topics.value.map { listOf(it.id, it.name, it.description, it.createdAt.toString(), it.lastUsedAt.toString()) }
        OhosStorage.write(TOPICS_FILE, Records.encode(rows))
    }

    private fun load(): List<Topic> {
        val rows = Records.decode(OhosStorage.read(TOPICS_FILE))
        if (rows.isEmpty()) {
            val seed = SampleTopics
            OhosStorage.write(
                TOPICS_FILE,
                Records.encode(
                    seed.map {
                        listOf(it.id, it.name, it.description, it.createdAt.toString(), it.lastUsedAt.toString())
                    }
                )
            )
            return seed
        }
        return rows.mapNotNull { row ->
            if (row.size < 3) return@mapNotNull null
            // 旧记录是 3 列（id/name/createdAt）；4 列多了 description；5 列再多了 lastUsedAt
            val hasDescription = row.size >= 4
            Topic(
                id = row[0],
                name = row[1],
                description = if (hasDescription) row[2] else "",
                createdAt = (if (hasDescription) row[3] else row[2]).toLongOrNull() ?: 0L,
                lastUsedAt = if (row.size >= 5) row[4].toLongOrNull() ?: 0L else 0L
            )
        }.sortedBy { it.name }
    }
}

// ---------------------------------------------------------------- 维基

class FileWikiRepository : WikiRepository {

    private val pagesFlow = MutableStateFlow<List<WikiPage>>(emptyList())
    private val sourcesFlow = MutableStateFlow<List<SourceDocument>>(emptyList())
    private val graphFlow = MutableStateFlow(WikiGraph(emptyList(), emptyList(), emptyList()))

    init {
        val storedPages = loadPages()
        val storedSources = loadSources()
        val seededPages = if (storedPages.isEmpty()) SampleWiki.pages() else storedPages
        val seededSources = if (storedSources.isEmpty()) SampleWiki.sources() else storedSources
        pagesFlow.value = seededPages.sortedBy { it.path }
        sourcesFlow.value = seededSources.sortedBy { it.filename }
        graphFlow.value = WikiGraphBuilder.build(pagesFlow.value, sourcesFlow.value)
        if (storedPages.isEmpty()) persistPages()
        if (storedSources.isEmpty()) persistSources()
    }

    override fun observePages(): StateFlow<List<WikiPage>> = pagesFlow.asStateFlow()

    override fun observeSources(): StateFlow<List<SourceDocument>> = sourcesFlow.asStateFlow()

    override fun observeGraph(): StateFlow<WikiGraph> = graphFlow.asStateFlow()

    override suspend fun getPage(path: String): WikiPage? = pagesFlow.value.firstOrNull { it.path == path }

    override suspend fun writePage(path: String, content: String) {
        val parsed = com.asd.plume.wiki.WikiMarkdown.parse(path, content)
        val frontmatter = parsed.frontmatter
        upsertPage(
            WikiPage(
                path = path,
                title = frontmatter?.title?.ifBlank { null }
                    ?: com.asd.plume.wiki.WikiMarkdown.fallbackTitle(path),
                description = frontmatter?.description.orEmpty(),
                date = frontmatter?.date.orEmpty(),
                tags = frontmatter?.tags.orEmpty(),
                body = parsed.body,
                updatedAt = nowMillis(),
                hasFrontmatter = frontmatter != null
            )
        )
    }

    override suspend fun upsertPage(page: WikiPage) = withContext(Dispatchers.Default) {
        val existing = pagesFlow.value.firstOrNull { it.path == page.path }
        val merged = page.copy(topicId = page.topicId ?: existing?.topicId)
        pagesFlow.value = (pagesFlow.value.filterNot { it.path == page.path } + merged).sortedBy { it.path }
        refreshGraph()
        persistPages()
    }

    override suspend fun setPageTopic(path: String, topicId: String?) = withContext(Dispatchers.Default) {
        pagesFlow.value = pagesFlow.value.map { if (it.path == path) it.copy(topicId = topicId) else it }
        persistPages()
    }

    override suspend fun deletePage(path: String) = withContext(Dispatchers.Default) {
        pagesFlow.value = pagesFlow.value.filterNot { it.path == path }
        refreshGraph()
        persistPages()
    }

    override suspend fun upsertSource(source: SourceDocument) = withContext(Dispatchers.Default) {
        sourcesFlow.value = (sourcesFlow.value.filterNot { it.id == source.id } + source)
            .sortedBy { it.filename }
        refreshGraph()
        persistSources()
    }

    override suspend fun deleteSource(id: String) = withContext(Dispatchers.Default) {
        sourcesFlow.value = sourcesFlow.value.filterNot { it.id == id }
        refreshGraph()
        persistSources()
    }

    override fun lint(): List<com.asd.plume.wiki.LintFinding> =
        com.asd.plume.wiki.WikiLint.run(pagesFlow.value, sourcesFlow.value, graphFlow.value)

    override fun search(
        query: String,
        scope: com.asd.plume.wiki.SearchScope,
        annotatedOnly: Boolean
    ): List<com.asd.plume.wiki.SearchHit> =
        com.asd.plume.wiki.WikiSearch.search(pagesFlow.value, sourcesFlow.value, query, scope, annotatedOnly)

    private fun refreshGraph() {
        graphFlow.value = WikiGraphBuilder.build(pagesFlow.value, sourcesFlow.value)
    }

    private fun persistPages() {
        val rows = pagesFlow.value.map { page ->
            listOf(
                page.path, page.title, page.description, page.date,
                page.tags.joinToString(","), page.body, page.updatedAt.toString(),
                if (page.hasFrontmatter) "1" else "0", page.topicId.orEmpty()
            )
        }
        OhosStorage.write(PAGES_FILE, Records.encode(rows))
    }

    private fun persistSources() {
        val rows = sourcesFlow.value.map { source ->
            listOf(
                source.id, source.filename, source.fileType, source.pageCount.toString(),
                source.content, source.annotationsText, source.tags.joinToString(","),
                source.updatedAt.toString()
            )
        }
        OhosStorage.write(SOURCES_FILE, Records.encode(rows))
    }

    private fun loadPages(): List<WikiPage> = Records.decode(OhosStorage.read(PAGES_FILE)).mapNotNull { row ->
        if (row.size < 8) return@mapNotNull null
        WikiPage(
            path = row[0],
            title = row[1],
            description = row[2],
            date = row[3],
            tags = row[4].split(",").filter { it.isNotBlank() },
            body = row[5],
            updatedAt = row[6].toLongOrNull() ?: 0L,
            hasFrontmatter = row[7] == "1",
            topicId = row.getOrNull(8)?.takeIf { it.isNotBlank() }
        )
    }

    private fun loadSources(): List<SourceDocument> =
        Records.decode(OhosStorage.read(SOURCES_FILE)).mapNotNull { row ->
            if (row.size < 8) return@mapNotNull null
            SourceDocument(
                id = row[0],
                filename = row[1],
                fileType = row[2],
                pageCount = row[3].toIntOrNull() ?: 0,
                content = row[4],
                annotationsText = row[5],
                tags = row[6].split(",").filter { it.isNotBlank() },
                updatedAt = row[7].toLongOrNull() ?: 0L
            )
        }
}

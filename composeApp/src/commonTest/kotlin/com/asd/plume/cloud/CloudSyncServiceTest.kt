package com.asd.plume.cloud

import com.asd.plume.data.InMemoryNoteRepository
import com.asd.plume.data.InMemoryTopicRepository
import com.asd.plume.data.SampleNotes
import com.asd.plume.data.SampleTopics
import com.asd.plume.domain.Note
import com.asd.plume.domain.Topic
import com.asd.plume.wiki.InMemoryWikiRepository
import com.asd.plume.wiki.SampleWiki
import com.asd.plume.wiki.SearchScope
import com.asd.plume.wiki.SourceDocument
import com.asd.plume.wiki.WikiPage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val SERVER = "http://sync.test"
private const val BASE = "$SERVER/api/v1"

private class FakeTransport : CloudTransport {
    val requests = mutableListOf<CloudHttpRequest>()
    var handler: suspend (CloudHttpRequest) -> CloudHttpResponse = {
        error("unexpected request ${it.method} ${it.url}")
    }

    override suspend fun send(request: CloudHttpRequest): CloudHttpResponse {
        requests.add(request)
        return handler(request)
    }

    fun pushRequests(): List<CloudHttpRequest> = requests.filter { it.url.endsWith("/api/v1/sync/push") }
    fun pullRequests(): List<CloudHttpRequest> = requests.filter { it.url.contains("/api/v1/sync/pull") }
    fun lastPushBody(): JsonObject = Json.parse(pushRequests().last().body!!).asObject()
    fun pushBodies(): List<JsonObject> = pushRequests().map { Json.parse(it.body!!).asObject() }
}

private class Harness(
    notesSeed: List<Note> = emptyList(),
    pagesSeed: List<WikiPage> = emptyList(),
    sourcesSeed: List<SourceDocument> = emptyList(),
    topicsSeed: List<Topic> = emptyList(),
    val store: InMemoryCloudStateStore = InMemoryCloudStateStore(),
) {
    val notes = InMemoryNoteRepository(notesSeed)
    val wiki = InMemoryWikiRepository(pagesSeed, sourcesSeed)
    val topics = InMemoryTopicRepository(topicsSeed)
    val transport = FakeTransport()
    val service = CloudSyncService(notes, wiki, topics, transport, store)
    val wrappedNotes = service.wrapNotes(notes)
    val wrappedWiki = service.wrapWiki(wiki)
    val wrappedTopics = service.wrapTopics(topics)

    fun persisted(): JsonObject = Json.parse(store.read() ?: error("nothing persisted")).asObject()

    fun dirtyKeys(kind: CloudRecordKind): Set<String> =
        persisted().objOrNull("dirty")?.objOrNull(kind.name)?.fields?.keys ?: emptySet()

    fun dirtyEntry(kind: CloudRecordKind, key: String): JsonObject? =
        persisted().objOrNull("dirty")?.objOrNull(kind.name)?.objOrNull(key)
}

private fun jsonResponse(status: Int, body: String) =
    CloudHttpResponse(status, body, mapOf("Content-Type" to "application/json"))

private fun authOk(token: String = "tok-1", username: String = "alice") = jsonResponse(
    200,
    """{"token":"$token","user":{"id":"u1","username":"$username","createdAt":1}}""",
)

private fun pushOk(applied: Int = 0, conflicts: String = """{"notes":[],"pages":[],"sources":[],"topics":[]}""") =
    jsonResponse(200, """{"cursor":0,"applied":$applied,"conflicts":$conflicts}""")

private fun pullPage(
    cursor: Long = 0,
    hasMore: Boolean = false,
    notes: List<String> = emptyList(),
    pages: List<String> = emptyList(),
    sources: List<String> = emptyList(),
    topics: List<String> = emptyList(),
) = jsonResponse(
    200,
    """{"cursor":$cursor,"hasMore":$hasMore,"notes":[${notes.joinToString(",")}],"pages":[${pages.joinToString(",")}],"sources":[${sources.joinToString(",")}],"topics":[${topics.joinToString(",")}]}""",
)

private fun errorResponse(status: Int, code: String, message: String = "server says $code") =
    jsonResponse(status, """{"error":{"code":"$code","message":"$message"}}""")

private fun countChanges(request: CloudHttpRequest): Int {
    val changes = Json.parse(request.body!!).asObject().obj("changes")
    return CloudRecordKind.entries.sumOf { kind ->
        changes.arrayOrEmpty(kind.name.lowercase()).size
    }
}

/** 一个最小的协议服务端替身：登录成功、push 按条数 applied、pull 返回脚本页。 */
private fun Harness.scriptHappyPath(pullResponse: (String) -> CloudHttpResponse = { pullPage() }, applied: (CloudHttpRequest) -> Int = { countChanges(it) }) {
    transport.handler = { req ->
        when {
            req.url == "$BASE/auth/login" || req.url == "$BASE/auth/register" -> authOk()
            req.url == "$BASE/sync/push" -> pushOk(applied = applied(req))
            req.url.startsWith("$BASE/sync/pull") -> pullResponse(req.url)
            req.url == "$BASE/auth/logout" -> jsonResponse(200, """{"ok":true}""")
            else -> error("unexpected ${req.method} ${req.url}")
        }
    }
}

class CloudSyncServiceTest {

    // ------------------------------------------------------------------ 登录 → 全量推送

    @Test
    fun loginPushesAllLocalRecordsThenPullsAndBecomesSynced() = runTest {
        val h = Harness()
        h.wrappedNotes.upsert(Note("n1", "Title", "Body", 1000, listOf("t1", "t2")))
        h.wrappedWiki.upsertPage(
            WikiPage("a.md", "A", "desc", "2026-01-01", listOf("x"), "# A", 1500, true, null),
        )
        val topic = h.wrappedTopics.ensure("Math")
        var busyDuringPush: Boolean? = null
        h.transport.handler = { req ->
            when {
                req.url == "$BASE/auth/login" -> authOk()
                req.url == "$BASE/sync/push" -> {
                    busyDuringPush = h.service.busy.value
                    pushOk(applied = countChanges(req))
                }
                req.url.startsWith("$BASE/sync/pull") -> pullPage()
                else -> error("unexpected ${req.method} ${req.url}")
            }
        }

        val result = h.service.login("$SERVER/", "alice", "secret")
        assertTrue(result.ok, result.message)
        assertEquals(3, result.pushed)
        assertEquals(0, result.pulled)
        assertEquals(0, result.conflicts)
        assertEquals("已同步：上传 3，下载 0，冲突 0", result.message)
        assertEquals(true, busyDuringPush)
        assertFalse(h.service.busy.value)

        val state = h.service.state.value
        assertTrue(state is CloudSyncState.Synced)
        assertEquals(SERVER, state.serverUrl)
        assertEquals("alice", state.username)
        assertTrue(state.lastSyncAt > 0)

        // 请求顺序：登录 → push → pull（末尾多余斜杠被去掉）。
        val login = h.transport.requests.first()
        assertEquals("POST", login.method)
        assertEquals("$BASE/auth/login", login.url)
        assertEquals("""{"username":"alice","password":"secret"}""", login.body)
        assertTrue(login.headers["Content-Type"]!!.startsWith("application/json"))

        val push = h.transport.pushRequests().single()
        assertEquals("Bearer tok-1", push.headers["Authorization"])
        val changes = h.transport.lastPushBody().obj("changes")
        val note = changes.arrayOrEmpty("notes").asObjectList().single()
        assertEquals("n1", note.string("id"))
        assertEquals("Title", note.string("title"))
        assertEquals("Body", note.string("content"))
        assertEquals(listOf("t1", "t2"), note.arrayOrEmpty("tags").asStringList())
        assertEquals(1000L, note.long("updatedAt"))
        assertEquals(false, note.bool("deleted", true))

        val page = changes.arrayOrEmpty("pages").asObjectList().single()
        assertEquals("a.md", page.string("path"))
        assertEquals("# A", page.string("body"))
        assertEquals(1500L, page.long("updatedAt"))
        assertEquals(true, page.bool("hasFrontmatter", false))

        val topicJson = changes.arrayOrEmpty("topics").asObjectList().single()
        assertEquals(topic.id, topicJson.string("id"))
        assertEquals("Math", topicJson.string("name"))
        assertEquals(
            maxOf(topic.lastUsedAt, topic.createdAt, h.dirtyEntryOrZero(CloudRecordKind.Topics, topic.id)),
            topicJson.long("updatedAt"),
        )
        assertEquals(0, changes.arrayOrEmpty("sources").size)

        // 落盘：token 在、脏集合清空、游标为 0。
        val persisted = h.persisted()
        assertEquals("tok-1", persisted.string("token"))
        assertEquals("alice", persisted.string("username"))
        assertEquals(SERVER, persisted.string("serverUrl"))
        assertEquals(0L, persisted.long("cursor"))
        assertTrue(h.dirtyKeys(CloudRecordKind.Notes).isEmpty())
        assertTrue(h.dirtyKeys(CloudRecordKind.Pages).isEmpty())
        assertTrue(h.dirtyKeys(CloudRecordKind.Topics).isEmpty())

        // 再同步：没有脏记录 → 不再发 push，只 pull。
        val pushesBefore = h.transport.pushRequests().size
        val second = h.service.syncNow()
        assertTrue(second.ok, second.message)
        assertEquals(0, second.pushed)
        assertEquals(pushesBefore, h.transport.pushRequests().size)
    }

    private fun Harness.dirtyEntryOrZero(kind: CloudRecordKind, key: String): Long =
        dirtyEntry(kind, key)?.longOrNull("updatedAt") ?: 0L

    // ------------------------------------------------------------------ 认证失败

    @Test
    fun loginFailureLeavesSignedOutAndLocalDataUntouched() = runTest {
        val h = Harness(notesSeed = listOf(Note("n1", "Local", "keep me", 1000)))
        h.transport.handler = { errorResponse(401, "invalid_credentials", "bad password") }

        val result = h.service.login(SERVER, "alice", "wrong")

        assertFalse(result.ok)
        assertEquals("用户名或密码错误", result.message)
        assertEquals(CloudSyncState.SignedOut(SERVER), h.service.state.value)
        assertEquals(1, h.transport.requests.size)
        assertNull(h.store.read())
        val notes = h.notes.observeNotes().first()
        assertEquals(listOf("n1"), notes.map { it.id })
        assertEquals("keep me", notes.single().content)
        assertFalse(h.service.busy.value)
    }

    @Test
    fun registerFailureUsernameTakenReturnsFriendlyMessage() = runTest {
        val h = Harness()
        h.transport.handler = { errorResponse(409, "username_taken") }

        val result = h.service.register(SERVER, "alice", "pw")

        assertFalse(result.ok)
        assertEquals("用户名已被占用", result.message)
        assertEquals("$BASE/auth/register", h.transport.requests.single().url)
        assertEquals(CloudSyncState.SignedOut(SERVER), h.service.state.value)
        assertTrue(h.transport.pushRequests().isEmpty())
        assertFalse(h.service.busy.value)
    }

    @Test
    fun invalidServerUrlIsRejectedWithoutNetwork() = runTest {
        val h = Harness()

        val result = h.service.login("sync.test", "alice", "pw")

        assertFalse(result.ok)
        assertTrue(result.message.contains("http://"))
        assertTrue(h.transport.requests.isEmpty())
        assertEquals(CloudSyncState.SignedOut(""), h.service.state.value)
    }

    @Test
    fun normalizeServerUrlRules() {
        assertEquals("http://sync.test", normalizeServerUrl("  http://sync.test/  "))
        assertEquals("https://sync.test", normalizeServerUrl("https://sync.test///"))
        assertEquals("HTTP://Host:8080", normalizeServerUrl("HTTP://Host:8080"))
        assertNull(normalizeServerUrl("sync.test"))
        assertNull(normalizeServerUrl("ftp://sync.test"))
        assertNull(normalizeServerUrl(""))
        assertNull(normalizeServerUrl("http://"))
        assertNull(normalizeServerUrl("http://a b"))
    }

    // ------------------------------------------------------------------ 拉取四类记录

    @Test
    fun pullAppliesAllFourKindsToInMemoryRepositories() = runTest {
        val h = Harness()
        val topicJson = """{"id":"tp1","name":"RemoteTopic","description":"td","createdAt":100,"lastUsedAt":900,"updatedAt":900,"deleted":false,"seq":1}"""
        val pageJson = """{"path":"remote.md","title":"Remote","description":"d","date":"2026-02-02","tags":["wiki"],"body":"body","hasFrontmatter":false,"topicId":"tp1","updatedAt":4000,"deleted":false,"seq":2}"""
        val sourceJson = """{"id":"s1","filename":"doc.pdf","fileType":"pdf","pageCount":3,"content":"pdf content","annotationsText":"ann","tags":["src"],"updatedAt":5000,"deleted":false,"seq":3}"""
        val noteJson = """{"id":"n1","title":"Remote Note","content":"remote body","tags":["r"],"updatedAt":3000,"deleted":false,"seq":4}"""
        h.scriptHappyPath(pullResponse = {
            pullPage(cursor = 4, notes = listOf(noteJson), pages = listOf(pageJson), sources = listOf(sourceJson), topics = listOf(topicJson))
        })

        val result = h.service.login(SERVER, "alice", "pw")
        assertTrue(result.ok, result.message)
        assertEquals(0, result.pushed)
        assertEquals(4, result.pulled)
        assertEquals(0, result.conflicts)

        val note = h.notes.observeNotes().first().single()
        assertEquals(Note("n1", "Remote Note", "remote body", 3000, listOf("r")), note)

        val page = h.wiki.observePages().value.single()
        assertEquals(
            WikiPage("remote.md", "Remote", "d", "2026-02-02", listOf("wiki"), "body", 4000, false, "tp1"),
            page,
        )

        val source = h.wiki.observeSources().value.single()
        assertEquals(
            SourceDocument("s1", "doc.pdf", "pdf", 3, "pdf content", "ann", listOf("src"), 5000),
            source,
        )

        val topic = h.topics.observeTopics().first().single()
        assertEquals(Topic("tp1", "RemoteTopic", "td", 100, 900), topic)

        // 应用远端记录不标脏。
        val persisted = h.persisted()
        assertTrue(persisted.obj("dirty").fields.values.all { (it as JsonObject).size == 0 })
        assertEquals(4L, persisted.long("cursor"))
        assertTrue(h.service.state.value is CloudSyncState.Synced)

        // 下一次同步从响应游标继续。
        val second = h.service.syncNow()
        assertTrue(second.ok, second.message)
        assertTrue(h.transport.pullRequests().last().url.endsWith("/api/v1/sync/pull?since=4&limit=500"))
    }

    // ------------------------------------------------------------------ 冲突

    @Test
    fun conflictAppliesServerCopyOverwritesLocalAndClearsDirty() = runTest {
        val h = Harness(notesSeed = listOf(Note("n1", "old", "old body", 1000)))
        val serverNote = """{"id":"n1","title":"server title","content":"server body","tags":["s"],"updatedAt":2000,"deleted":false,"seq":5}"""
        h.scriptHappyPath(
            pullResponse = { pullPage(cursor = 1) },
            applied = { 0 },
        )
        // 覆盖 push 处理为带冲突的响应。
        val baseHandler = h.transport.handler
        h.transport.handler = { req ->
            if (req.url == "$BASE/sync/push") {
                pushOk(applied = 0, conflicts = """{"notes":[$serverNote],"pages":[],"sources":[],"topics":[]}""")
            } else {
                baseHandler(req)
            }
        }

        val result = h.service.login(SERVER, "alice", "pw")
        assertTrue(result.ok, result.message)
        assertEquals(0, result.pushed)
        assertEquals(1, result.conflicts)
        assertEquals(0, result.pulled)
        assertTrue(result.message.contains("冲突 1"))

        val note = h.notes.observeNotes().first().single()
        assertEquals("server title", note.title)
        assertEquals("server body", note.content)
        assertEquals(2000L, note.updatedAt)
        assertEquals(listOf("s"), note.tags)
        assertTrue(h.dirtyKeys(CloudRecordKind.Notes).isEmpty())
        assertTrue(h.service.state.value is CloudSyncState.Synced)
    }

    // ------------------------------------------------------------------ 墓碑

    @Test
    fun localDeleteSendsTombstoneAndClearsDirty() = runTest {
        val h = Harness(notesSeed = listOf(Note("n1", "t", "c", 1000)))
        h.scriptHappyPath()
        assertTrue(h.service.login(SERVER, "alice", "pw").ok)
        assertEquals(listOf("n1"), h.notes.observeNotes().first().map { it.id })

        h.wrappedNotes.delete("n1")
        val entry = h.dirtyEntry(CloudRecordKind.Notes, "n1")
        assertNotNull(entry)
        assertEquals(true, entry.bool("deleted", false))
        val deletedAt = entry.long("updatedAt")

        val result = h.service.syncNow()
        assertTrue(result.ok, result.message)
        assertEquals(1, result.pushed)

        val tombstone = h.transport.lastPushBody().obj("changes").arrayOrEmpty("notes").asObjectList().single()
        assertEquals(setOf("id", "updatedAt", "deleted"), tombstone.fields.keys)
        assertEquals("n1", tombstone.string("id"))
        assertEquals(true, tombstone.bool("deleted", false))
        assertEquals(deletedAt, tombstone.long("updatedAt"))
        assertTrue(h.dirtyKeys(CloudRecordKind.Notes).isEmpty())
    }

    @Test
    fun remoteTombstonesDeleteLocalRecordsAndAreCounted() = runTest {
        val h = Harness(
            notesSeed = listOf(Note("n1", "t", "c", 1000)),
            pagesSeed = listOf(WikiPage("p.md", "P", "", "", emptyList(), "body", 1000)),
            sourcesSeed = listOf(SourceDocument("s1", "f.pdf", "pdf", 1, "c", "", emptyList(), 1000)),
            topicsSeed = listOf(Topic("tp1", "T", "", 100, 200)),
        )
        h.scriptHappyPath(
            pullResponse = {
                pullPage(
                    cursor = 10,
                    notes = listOf("""{"id":"n1","updatedAt":3000,"deleted":true,"seq":4}"""),
                    pages = listOf("""{"path":"p.md","updatedAt":3000,"deleted":true,"seq":3}"""),
                    sources = listOf("""{"id":"s1","updatedAt":3000,"deleted":true,"seq":2}"""),
                    topics = listOf("""{"id":"tp1","updatedAt":3000,"deleted":true,"seq":1}"""),
                )
            },
        )

        val result = h.service.login(SERVER, "alice", "pw")
        assertTrue(result.ok, result.message)
        assertEquals(4, result.pushed)
        assertEquals(4, result.pulled)

        assertTrue(h.notes.observeNotes().first().isEmpty())
        assertTrue(h.wiki.observePages().value.isEmpty())
        assertTrue(h.wiki.observeSources().value.isEmpty())
        assertTrue(h.topics.observeTopics().first().isEmpty())
        assertTrue(h.dirtyKeys(CloudRecordKind.Notes).isEmpty())
        assertTrue(h.dirtyKeys(CloudRecordKind.Pages).isEmpty())
        assertTrue(h.dirtyKeys(CloudRecordKind.Sources).isEmpty())
        assertTrue(h.dirtyKeys(CloudRecordKind.Topics).isEmpty())
        assertEquals(10L, h.persisted().long("cursor"))
    }

    // ------------------------------------------------------------------ 分页

    @Test
    fun pullPaginationAdvancesCursorAndAppliesAllPages() = runTest {
        val h = Harness()
        h.scriptHappyPath(pullResponse = { url ->
            when {
                url.contains("since=0&") -> pullPage(
                    cursor = 2, hasMore = true,
                    notes = listOf("""{"id":"a","title":"A","content":"","tags":[],"updatedAt":1,"deleted":false}"""),
                )
                url.contains("since=2&") -> pullPage(
                    cursor = 5, hasMore = true,
                    notes = listOf("""{"id":"b","title":"B","content":"","tags":[],"updatedAt":2,"deleted":false}"""),
                )
                url.contains("since=5&") -> pullPage(
                    cursor = 7, hasMore = false,
                    notes = listOf("""{"id":"c","title":"C","content":"","tags":[],"updatedAt":3,"deleted":false}"""),
                )
                else -> error("unexpected pull url $url")
            }
        })

        val result = h.service.login(SERVER, "alice", "pw")
        assertTrue(result.ok, result.message)
        assertEquals(3, result.pulled)

        val sinceList = h.transport.pullRequests().map { it.url.substringAfter("since=").substringBefore("&") }
        assertEquals(listOf("0", "2", "5"), sinceList)
        assertTrue(h.transport.pullRequests().all { it.url.endsWith("limit=500") })

        assertEquals(setOf("a", "b", "c"), h.notes.observeNotes().first().map { it.id }.toSet())
        assertEquals(7L, h.persisted().long("cursor"))
        assertTrue(h.service.state.value is CloudSyncState.Synced)
    }

    // ------------------------------------------------------------------ 持久化与恢复

    @Test
    fun stateAndDirtySurviveNewServiceOverSameStore() = runTest {
        val store = InMemoryCloudStateStore()
        val notes = InMemoryNoteRepository(listOf(Note("n1", "one", "c", 1000)))
        val wiki = InMemoryWikiRepository(emptyList(), emptyList())
        val topics = InMemoryTopicRepository(emptyList())
        val transport1 = FakeTransport()
        val service1 = CloudSyncService(notes, wiki, topics, transport1, store)
        transport1.handler = { req ->
            when {
                req.url == "$BASE/auth/login" -> authOk()
                req.url == "$BASE/sync/push" -> pushOk(applied = countChanges(req))
                req.url.startsWith("$BASE/sync/pull") -> pullPage(cursor = 7)
                else -> error("unexpected ${req.method} ${req.url}")
            }
        }
        val wrapped = service1.wrapNotes(notes)
        assertTrue(service1.login(SERVER, "alice", "pw").ok)
        val syncedState = service1.state.value as CloudSyncState.Synced
        assertEquals(7L, Json.parse(store.read()!!).asObject().long("cursor"))

        // 离线编辑：只写本地并标脏，不触网。
        wrapped.upsert(Note("n2", "two", "offline", 2000))
        val requestsBefore = transport1.requests.size

        // 新实例（重启）：从同一 store 恢复，不自动联网。
        val transport2 = FakeTransport()
        val service2 = CloudSyncService(notes, wiki, topics, transport2, store)
        assertEquals(syncedState, service2.state.value)
        assertTrue(service2.busy.value.not())
        assertTrue(transport2.requests.isEmpty())
        assertEquals(requestsBefore, transport1.requests.size) // restore() 不发请求

        // 再同步：只推 n2，且沿用保存的 token 与游标 7。
        transport2.handler = { req ->
            when {
                req.url == "$BASE/sync/push" -> pushOk(applied = countChanges(req))
                req.url.startsWith("$BASE/sync/pull") -> pullPage(cursor = 7)
                else -> error("unexpected ${req.method} ${req.url}")
            }
        }
        val result = service2.syncNow()
        assertTrue(result.ok, result.message)
        assertEquals(1, result.pushed)

        val push = transport2.pushRequests().single()
        assertEquals("Bearer tok-1", push.headers["Authorization"])
        val pushedNotes = transport2.lastPushBody().obj("changes").arrayOrEmpty("notes").asObjectList()
        assertEquals(listOf("n2"), pushedNotes.map { it.string("id") })
        assertEquals("offline", pushedNotes.single().string("content"))
        assertEquals(2000L, pushedNotes.single().long("updatedAt"))
        assertTrue(transport2.pullRequests().single().url.endsWith("since=7&limit=500"))
        assertTrue(service2.state.value is CloudSyncState.Synced)
    }

    @Test
    fun restoreReadsTokenAndDirtyFromPersistedJsonWithoutNetwork() = runTest {
        val persisted = """{"version":1,"serverUrl":"http://x.test","username":"alice","token":"tok-9","cursor":3,"lastSyncAt":99,"dirty":{"Notes":{"n1":{"deleted":true,"updatedAt":123}}}}"""
        val store = InMemoryCloudStateStore(persisted)
        val notes = InMemoryNoteRepository(emptyList())
        val wiki = InMemoryWikiRepository(emptyList(), emptyList())
        val topics = InMemoryTopicRepository(emptyList())
        val transport = FakeTransport()
        val service = CloudSyncService(notes, wiki, topics, transport, store)

        assertEquals(CloudSyncState.Synced("http://x.test", "alice", 99), service.state.value)
        service.restore()
        service.restore()
        assertEquals(CloudSyncState.Synced("http://x.test", "alice", 99), service.state.value)
        assertTrue(transport.requests.isEmpty())

        // 恢复出来的脏 tombstone 会被推送。
        transport.handler = { req ->
            when {
                req.url == "http://x.test/api/v1/sync/push" -> pushOk(applied = 1)
                req.url.startsWith("http://x.test/api/v1/sync/pull") -> pullPage(cursor = 3)
                else -> error("unexpected ${req.method} ${req.url}")
            }
        }
        val result = service.syncNow()
        assertTrue(result.ok, result.message)
        assertEquals(1, result.pushed)
        val tombstone = Json.parse(transport.pushRequests().single().body!!).asObject()
            .obj("changes").arrayOrEmpty("notes").asObjectList().single()
        assertEquals("n1", tombstone.string("id"))
        assertEquals(123L, tombstone.long("updatedAt"))
        assertEquals(true, tombstone.bool("deleted", false))
        assertTrue(transport.pullRequests().single().url.contains("since=3&"))
    }

    @Test
    fun restoreWithoutTokenOrWithCorruptDataBecomesSignedOut() = runTest {
        val noToken = """{"version":1,"serverUrl":"http://x.test","username":"alice","token":null,"cursor":3,"lastSyncAt":0,"dirty":{}}"""
        val store1 = InMemoryCloudStateStore(noToken)
        val service1 = CloudSyncService(
            InMemoryNoteRepository(emptyList()), InMemoryWikiRepository(emptyList(), emptyList()),
            InMemoryTopicRepository(emptyList()), FakeTransport(), store1,
        )
        assertEquals(CloudSyncState.SignedOut("http://x.test"), service1.state.value)

        val store2 = InMemoryCloudStateStore("not json at all")
        val service2 = CloudSyncService(
            InMemoryNoteRepository(emptyList()), InMemoryWikiRepository(emptyList(), emptyList()),
            InMemoryTopicRepository(emptyList()), FakeTransport(), store2,
        )
        assertEquals(CloudSyncState.SignedOut(""), service2.state.value)

        val store3 = InMemoryCloudStateStore(null)
        val service3 = CloudSyncService(
            InMemoryNoteRepository(emptyList()), InMemoryWikiRepository(emptyList(), emptyList()),
            InMemoryTopicRepository(emptyList()), FakeTransport(), store3,
        )
        assertEquals(CloudSyncState.SignedOut(""), service3.state.value)
    }

    // ------------------------------------------------------------------ 错误路径

    @Test
    fun unauthorizedOnSyncClearsTokenKeepsDirtyAndReturnsSignedOut() = runTest {
        val h = Harness(notesSeed = listOf(Note("n1", "one", "c", 1000)))
        h.scriptHappyPath(pullResponse = { pullPage(cursor = 3) })
        assertTrue(h.service.login(SERVER, "alice", "pw").ok)

        h.wrappedNotes.upsert(Note("n2", "two", "c", 2000))
        h.transport.handler = { req ->
            when {
                req.url == "$BASE/sync/push" -> errorResponse(401, "unauthorized")
                else -> error("unexpected ${req.method} ${req.url}")
            }
        }

        val result = h.service.syncNow()
        assertFalse(result.ok)
        assertEquals("登录已过期，请重新登录", result.message)
        assertEquals(CloudSyncState.SignedOut(SERVER), h.service.state.value)
        assertFalse(h.service.busy.value)

        val persisted = h.persisted()
        assertNull(persisted.stringOrNull("token"))
        assertEquals("alice", persisted.string("username"))
        assertEquals(3L, persisted.long("cursor"))
        assertTrue(h.dirtyKeys(CloudRecordKind.Notes).contains("n2"))
        // 本地数据未丢。
        assertEquals(setOf("n1", "n2"), h.notes.observeNotes().first().map { it.id }.toSet())

        // 重启后是未登录，且同步返回未登录、不会清掉脏记录。
        val service2 = CloudSyncService(h.notes, h.wiki, h.topics, FakeTransport(), h.store)
        assertEquals(CloudSyncState.SignedOut(SERVER), service2.state.value)
        val r2 = service2.syncNow()
        assertFalse(r2.ok)
        assertEquals("未登录", r2.message)
        assertTrue(h.dirtyKeys(CloudRecordKind.Notes).contains("n2"))
    }

    @Test
    fun transportExceptionSetsFailedAndPreservesLocalDataAndDirty() = runTest {
        val h = Harness(notesSeed = listOf(Note("n1", "one", "c", 1000)))
        h.scriptHappyPath(pullResponse = { pullPage(cursor = 2) })
        assertTrue(h.service.login(SERVER, "alice", "pw").ok)

        h.wrappedNotes.upsert(Note("n2", "two", "c", 2000))
        h.transport.handler = { throw CloudTransportException("network down") }

        val result = h.service.syncNow()
        assertFalse(result.ok)
        assertEquals("network down", result.message)
        assertEquals(CloudSyncState.Failed(SERVER, "alice", "network down"), h.service.state.value)
        assertFalse(h.service.busy.value)
        assertTrue(h.dirtyKeys(CloudRecordKind.Notes).contains("n2"))
        assertEquals(setOf("n1", "n2"), h.notes.observeNotes().first().map { it.id }.toSet())
        assertEquals("tok-1", h.persisted().string("token"))

        // 网络恢复后脏记录照常推送。
        h.scriptHappyPath()
        val retry = h.service.syncNow()
        assertTrue(retry.ok, retry.message)
        assertEquals(1, retry.pushed)
        val pushed = h.transport.lastPushBody().obj("changes").arrayOrEmpty("notes").asObjectList()
        assertEquals(listOf("n2"), pushed.map { it.string("id") })
        assertTrue(h.service.state.value is CloudSyncState.Synced)
    }

    @Test
    fun httpErrorSetsFailedWithMessageAndKeepsDirty() = runTest {
        val h = Harness(notesSeed = listOf(Note("n1", "one", "c", 1000)))
        h.scriptHappyPath()
        assertTrue(h.service.login(SERVER, "alice", "pw").ok)

        h.wrappedNotes.upsert(Note("n2", "two", "c", 2000))
        h.transport.handler = { errorResponse(500, "internal_error") }

        val result = h.service.syncNow()
        assertFalse(result.ok)
        assertEquals("服务器内部错误，请稍后再试", result.message)
        assertEquals(CloudSyncState.Failed(SERVER, "alice", "服务器内部错误，请稍后再试"), h.service.state.value)
        assertTrue(h.dirtyKeys(CloudRecordKind.Notes).contains("n2"))
        assertEquals("tok-1", h.persisted().string("token"))
    }

    @Test
    fun syncWithoutLoginReturnsNotLoggedInWithoutNetwork() = runTest {
        val h = Harness()
        val result = h.service.syncNow()
        assertFalse(result.ok)
        assertEquals("未登录", result.message)
        assertEquals(CloudSyncState.SignedOut(""), h.service.state.value)
        assertTrue(h.transport.requests.isEmpty())
    }

    @Test
    fun logoutCallsServerBestEffortAndClearsSession() = runTest {
        val h = Harness(notesSeed = listOf(Note("n1", "one", "c", 1000)))
        h.scriptHappyPath(pullResponse = { pullPage(cursor = 2) })
        assertTrue(h.service.login(SERVER, "alice", "pw").ok)
        assertEquals(2L, h.persisted().long("cursor"))

        val result = h.service.logout()
        assertTrue(result.ok)
        assertEquals(CloudSyncState.SignedOut(SERVER), h.service.state.value)

        val logout = h.transport.requests.last()
        assertEquals("$BASE/auth/logout", logout.url)
        assertEquals("Bearer tok-1", logout.headers["Authorization"])

        val persisted = h.persisted()
        assertNull(persisted.stringOrNull("token"))
        assertEquals(0L, persisted.long("cursor"))
        assertTrue(h.dirtyKeys(CloudRecordKind.Notes).isEmpty())
        assertEquals("alice", persisted.string("username"))
    }

    @Test
    fun logoutIgnoresServerFailure() = runTest {
        val h = Harness(notesSeed = listOf(Note("n1", "one", "c", 1000)))
        h.scriptHappyPath()
        assertTrue(h.service.login(SERVER, "alice", "pw").ok)
        h.transport.handler = { throw CloudTransportException("offline") }

        val result = h.service.logout()
        assertTrue(result.ok)
        assertEquals(CloudSyncState.SignedOut(SERVER), h.service.state.value)
        assertNull(h.persisted().stringOrNull("token"))
    }

    // ------------------------------------------------------------------ 包装仓库标脏

    @Test
    fun wrappedRepositoriesMarkDirtyOnEveryMutationAndLeaveReadsUntouched() = runTest {
        val page = WikiPage("p.md", "P", "", "", emptyList(), "body", 5000)
        val source = SourceDocument("s1", "f.pdf", "pdf", 1, "c", "", emptyList(), 1000)
        val h = Harness(pagesSeed = listOf(page), sourcesSeed = listOf(source))

        // 读透传：不标脏。
        assertEquals(listOf(page), h.wrappedWiki.observePages().value)
        assertEquals(page, h.wrappedWiki.getPage("p.md"))
        assertEquals(1, h.wrappedWiki.observeSources().value.size)
        h.wrappedWiki.lint()
        h.wrappedWiki.search("body", SearchScope.All, false)
        assertNull(h.store.read(), "reads must not persist or mark dirty")

        // notes
        h.wrappedNotes.upsert(Note("n1", "t", "c", 100))
        assertTrue(h.dirtyKeys(CloudRecordKind.Notes).contains("n1"))
        assertEquals(false, h.dirtyEntry(CloudRecordKind.Notes, "n1")!!.bool("deleted", true))
        h.wrappedNotes.delete("n1")
        assertEquals(true, h.dirtyEntry(CloudRecordKind.Notes, "n1")!!.bool("deleted", false))
        assertTrue(h.notes.observeNotes().first().isEmpty())

        // wiki pages / sources
        h.wrappedWiki.writePage("w.md", "# W\nhello")
        assertTrue(h.dirtyKeys(CloudRecordKind.Pages).contains("w.md"))
        assertTrue(h.wiki.getPage("w.md")!!.body.contains("hello"))

        h.wrappedWiki.upsertPage(WikiPage("w2.md", "W2", "", "", emptyList(), "b", 100))
        assertTrue(h.dirtyKeys(CloudRecordKind.Pages).contains("w2.md"))

        h.wrappedWiki.setPageTopic("w2.md", "tp1")
        assertEquals("tp1", h.wiki.getPage("w2.md")!!.topicId)
        assertTrue(h.wiki.getPage("w2.md")!!.updatedAt > 100, "setPageTopic must bump updatedAt")
        assertTrue(h.dirtyKeys(CloudRecordKind.Pages).contains("w2.md"))
        // p.md 原有 updatedAt=5000，setPageTopic 后也必须被提升。
        h.wrappedWiki.setPageTopic("p.md", "tp1")
        assertTrue(h.wiki.getPage("p.md")!!.updatedAt > 5000)

        h.wrappedWiki.deletePage("w2.md")
        assertEquals(true, h.dirtyEntry(CloudRecordKind.Pages, "w2.md")!!.bool("deleted", false))
        assertNull(h.wiki.getPage("w2.md"))

        h.wrappedWiki.upsertSource(SourceDocument("s2", "g.pdf", "pdf", 2, "c", "a", listOf("x"), 200))
        assertTrue(h.dirtyKeys(CloudRecordKind.Sources).contains("s2"))
        h.wrappedWiki.deleteSource("s1")
        assertEquals(true, h.dirtyEntry(CloudRecordKind.Sources, "s1")!!.bool("deleted", false))
        assertTrue(h.wiki.observeSources().value.none { it.id == "s1" })

        // topics
        val topic = h.wrappedTopics.ensure("Math")
        assertTrue(h.dirtyKeys(CloudRecordKind.Topics).contains(topic.id))
        h.wrappedTopics.rename(topic.id, "Mathematics")
        assertEquals("Mathematics", h.topics.observeTopics().first().single().name)
        assertTrue(h.dirtyKeys(CloudRecordKind.Topics).contains(topic.id))
        h.wrappedTopics.markUsed(topic.id)
        assertTrue(h.dirtyKeys(CloudRecordKind.Topics).contains(topic.id))
        h.wrappedTopics.delete(topic.id)
        assertEquals(true, h.dirtyEntry(CloudRecordKind.Topics, topic.id)!!.bool("deleted", false))
        assertTrue(h.topics.observeTopics().first().isEmpty())
    }

    @Test
    fun setPageTopicChangesArePushedWithFreshTimestamp() = runTest {
        val h = Harness(pagesSeed = listOf(WikiPage("p.md", "P", "", "", emptyList(), "b", 5000)))
        h.scriptHappyPath()
        assertTrue(h.service.login(SERVER, "alice", "pw").ok)
        assertEquals(1, h.transport.pushRequests().size)

        h.wrappedWiki.setPageTopic("p.md", "tp1")
        val localUpdatedAt = h.wiki.getPage("p.md")!!.updatedAt

        val result = h.service.syncNow()
        assertTrue(result.ok, result.message)
        assertEquals(1, result.pushed)
        val page = h.transport.lastPushBody().obj("changes").arrayOrEmpty("pages").asObjectList().single()
        assertEquals("p.md", page.string("path"))
        assertEquals("tp1", page.string("topicId"))
        assertEquals(localUpdatedAt, page.long("updatedAt"))
        assertTrue(page.long("updatedAt") > 5000)
    }

    // ------------------------------------------------------------------ TopicRepository.upsert

    @Test
    fun topicUpsertOverwritesByIdAndResolvesNameCollisions() = runTest {
        val repo = InMemoryTopicRepository(emptyList())
        repo.upsert(Topic("t1", "Math", "desc", 100, 200))
        assertEquals(listOf(Topic("t1", "Math", "desc", 100, 200)), repo.observeTopics().first())

        // 同 id 整体覆盖 5 个字段。
        repo.upsert(Topic("t1", "Physics", "new desc", 150, 250))
        assertEquals(listOf(Topic("t1", "Physics", "new desc", 150, 250)), repo.observeTopics().first())

        // 不同 id、与现有记录同名（忽略大小写）的旧记录被替换。
        repo.upsert(Topic("t2", "physics", "from server", 300, 400))
        assertEquals(listOf(Topic("t2", "physics", "from server", 300, 400)), repo.observeTopics().first())

        // ensure 保持去重语义。
        val ensured = repo.ensure("PHYSICS", "x")
        assertEquals("t2", ensured.id)
        assertEquals("from server", ensured.description)
        assertEquals(1, repo.observeTopics().first().size)
    }

    @Test
    fun topicPushTimestampIsMaxOfDirtyLastUsedAndCreatedAt() = runTest {
        val h = Harness()
        // 直接写入一个 lastUsedAt 远大于 createdAt 的 topic，并手工标脏（时间戳较旧）。
        h.topics.upsert(Topic("tp1", "Old", "d", 100, 9000))
        h.service.markDirty(CloudRecordKind.Topics, "tp1", deleted = false, updatedAt = 500)
        h.scriptHappyPath()

        val result = h.service.login(SERVER, "alice", "pw")
        assertTrue(result.ok, result.message)
        val topic = h.transport.lastPushBody().obj("changes").arrayOrEmpty("topics").asObjectList().single()
        assertEquals("tp1", topic.string("id"))
        assertEquals(9000L, topic.long("updatedAt")) // max(500, 9000, 100)
        assertEquals(9000L, topic.long("lastUsedAt"))
        assertEquals(100L, topic.long("createdAt"))
    }

    // ------------------------------------------------------------------ 评审修复回归

    @Test
    fun pullKeepsNewerLocalDirtyEditAndClearsDirtyWhenRemoteWins() = runTest {
        // 场景 A：同步进行中本地把 n1 改成更新的版本（脏时间 5000），拉到的远端快照只到 2000 → 不能覆盖本地。
        val a = Harness(notesSeed = listOf(Note("n1", "local-new", "c", 5000)))
        a.transport.handler = { req ->
            when {
                req.url == "$BASE/auth/login" -> authOk()
                req.url == "$BASE/sync/push" -> pushOk()
                req.url.startsWith("$BASE/sync/pull") -> {
                    // 模拟推送清脏之后、拉取应用之前，用户又改了这条笔记。
                    a.service.markDirty(CloudRecordKind.Notes, "n1", deleted = false, updatedAt = 5000)
                    pullPage(
                        cursor = 1,
                        notes = listOf("""{"id":"n1","title":"remote-old","content":"r","updatedAt":2000,"deleted":false}"""),
                    )
                }
                else -> error("unexpected ${req.url}")
            }
        }
        val ra = a.service.login(SERVER, "alice", "pw")
        assertTrue(ra.ok, ra.message)
        assertEquals("local-new", a.notes.get("n1")?.title)
        assertTrue("n1" in a.dirtyKeys(CloudRecordKind.Notes))

        // 场景 B：远端版本更新（9000 > 5000）→ 应用远端并清掉脏记录。
        val b = Harness(notesSeed = listOf(Note("n1", "local-old", "c", 5000)))
        b.transport.handler = { req ->
            when {
                req.url == "$BASE/auth/login" -> authOk()
                req.url == "$BASE/sync/push" -> pushOk()
                req.url.startsWith("$BASE/sync/pull") -> {
                    b.service.markDirty(CloudRecordKind.Notes, "n1", deleted = false, updatedAt = 5000)
                    pullPage(
                        cursor = 1,
                        notes = listOf("""{"id":"n1","title":"remote-new","content":"r","updatedAt":9000,"deleted":false}"""),
                    )
                }
                else -> error("unexpected ${req.url}")
            }
        }
        val rb = b.service.login(SERVER, "alice", "pw")
        assertTrue(rb.ok, rb.message)
        assertEquals("remote-new", b.notes.get("n1")?.title)
        assertFalse("n1" in b.dirtyKeys(CloudRecordKind.Notes))
    }

    @Test
    fun failedLoginDoesNotHideAnActiveSession() = runTest {
        val h = Harness()
        h.scriptHappyPath()
        val first = h.service.login(SERVER, "alice", "pw")
        assertTrue(first.ok, first.message)
        val before = h.service.state.value
        assertTrue(before is CloudSyncState.Synced, "expected Synced, was $before")

        h.transport.handler = { errorResponse(401, "invalid_credentials") }
        val second = h.service.login(SERVER, "bob", "wrong")
        assertFalse(second.ok)
        // 旧会话仍然有效：状态不能被改成 SignedOut。
        assertEquals(before, h.service.state.value)
    }

    @Test
    fun unavailableTransportReportsDisabled() {
        val service = CloudSyncService(
            InMemoryNoteRepository(emptyList()),
            InMemoryWikiRepository(emptyList(), emptyList()),
            InMemoryTopicRepository(emptyList()),
            UnavailableCloudTransport,
            InMemoryCloudStateStore(),
        )
        assertEquals(CloudSyncState.Disabled, service.state.value)
    }

    @Test
    fun firstLoginDoesNotUploadBuiltInSampleData() = runTest {
        val h = Harness(
            notesSeed = SampleNotes,
            pagesSeed = SampleWiki.pages(),
            sourcesSeed = SampleWiki.sources(),
            topicsSeed = SampleTopics,
        )
        h.scriptHappyPath()
        val r = h.service.login(SERVER, "alice", "pw")
        assertTrue(r.ok, r.message)
        for (kind in CloudRecordKind.entries) {
            assertTrue(h.dirtyKeys(kind).isEmpty(), "sample records of $kind must not be uploaded")
        }
        assertTrue(h.transport.pushRequests().isEmpty())
        assertTrue(h.notes.observeNotes().first().isNotEmpty()) // 本地示例内容原样保留
    }

    @Test
    fun writePageKeepsPageTopicAssignment() = runTest {
        val repo = InMemoryWikiRepository(emptyList(), emptyList())
        repo.upsertPage(WikiPage("a.md", "A", "", "", emptyList(), "body", 1000, true, "t1"))
        repo.writePage("a.md", "---\ntitle: A2\n---\nnew body")
        val page = repo.getPage("a.md")
        assertEquals("t1", page?.topicId)
        assertEquals("new body", page?.body)
    }
}

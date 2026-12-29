package com.asd.plume.cloud

import com.asd.plume.domain.Note
import com.asd.plume.domain.NoteRepository
import com.asd.plume.domain.Topic
import com.asd.plume.domain.TopicRepository
import com.asd.plume.data.SampleNotes
import com.asd.plume.data.SampleTopics
import com.asd.plume.platform.nowMillis
import com.asd.plume.wiki.LintFinding
import com.asd.plume.wiki.SampleWiki
import com.asd.plume.wiki.SearchHit
import com.asd.plume.wiki.SearchScope
import com.asd.plume.wiki.SourceDocument
import com.asd.plume.wiki.WikiGraph
import com.asd.plume.wiki.WikiPage
import com.asd.plume.wiki.WikiRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 云端同步核心（协议 v1，见 docs/cloud-sync-protocol.md §8 / §9）。
 *
 * 纯 commonMain Kotlin：不依赖 Compose、平台 API 或任何新库。
 *
 * 数据流：
 * - 本地写入走 [wrapNotes]/[wrapWiki]/[wrapTopics] 返回的包装仓库：先落本地仓库，
 *   再 [markDirty] 记下 `(kind, key, deleted, updatedAt)` 并立即持久化，所以离线编辑重启后仍在。
 * - [syncNow] 用 [Mutex] 串行：先按脏集合分批 push（每批 ≤ [MAX_PUSH_CHANGES] 条），
 *   服务端冲突（云端更新）直接覆盖本地并清脏；再按游标循环 pull 直到 `hasMore=false`，
 *   应用远端记录时走**原始**仓库、不标脏。
 * - 401：清 token，保留游标/脏集合/用户名，状态回到 [CloudSyncState.SignedOut]；
 *   其它错误：状态 [CloudSyncState.Failed]，本地数据与脏集合原样保留。
 *
 * 时间戳约定（LWW，服务端赢平局）：
 * - notes / pages / sources 推送时使用本地记录自身的 `updatedAt`；
 *   `setPageTopic` 会先把本地页面的 `updatedAt` 提到当前时间（仓库实现只改 topicId 不碰时间戳，
 *   不提升的话服务端会以旧时间把这次归属变更判成冲突并覆盖掉）。
 * - topics 的 `updatedAt` 是同步专用字段，推送时取
 *   `max(脏记录时间戳, topic.lastUsedAt, topic.createdAt)`，这样 markUsed/rename 都能让时间前进。
 * - tombstone 使用脏记录里的 `updatedAt`。
 */
class CloudSyncService(
    private val notes: NoteRepository,
    private val wiki: WikiRepository,
    private val topics: TopicRepository,
    private val transport: CloudTransport,
    private val stateStore: CloudStateStore,
) {

    private val mutex = Mutex()

    private val _state = MutableStateFlow<CloudSyncState>(CloudSyncState.Disabled)
    val state: StateFlow<CloudSyncState> = _state.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    // 会话与同步进度（都由本类维护；restore() 从 stateStore 重新装载）。
    private var serverUrl: String = ""
    private var username: String = ""
    private var token: String? = null
    private var cursor: Long = 0L
    private var lastSyncAt: Long = 0L
    private var boundAccount: String? = null
    private val dirty = LinkedHashMap<CloudRecordKind, LinkedHashMap<String, CloudDirtyEntry>>()

    init {
        restore()
    }

    // ------------------------------------------------------------------ 会话状态

    /**
     * 从 [stateStore] 重新装载状态；可重复调用（幂等）。
     *
     * - 没有持久数据 / 数据损坏 → [CloudSyncState.SignedOut]（serverUrl 为空）；
     * - 有 token → [CloudSyncState.Synced]（只恢复状态，不发起任何网络请求）；
     * - 无 token → [CloudSyncState.SignedOut]（保留上次的 serverUrl）。
     */
    fun restore() {
        val raw = try {
            stateStore.read()
        } catch (e: Exception) {
            null
        }
        val loaded = if (raw.isNullOrBlank()) {
            null
        } else {
            try {
                PersistedCloudState.parse(raw)
            } catch (e: Exception) {
                null
            }
        }
        if (loaded == null) {
            serverUrl = ""
            username = ""
            token = null
            cursor = 0L
            lastSyncAt = 0L
            boundAccount = null
            dirty.clear()
            _state.value = if (transport is UnavailableCloudTransport) {
                CloudSyncState.Disabled
            } else {
                CloudSyncState.SignedOut("")
            }
            return
        }
        serverUrl = loaded.serverUrl
        username = loaded.username
        token = loaded.token
        cursor = loaded.cursor
        lastSyncAt = loaded.lastSyncAt
        boundAccount = loaded.boundAccount
        dirty.clear()
        for ((kind, entries) in loaded.dirty) {
            dirty[kind] = LinkedHashMap(entries)
        }
        _state.value = if (transport is UnavailableCloudTransport) {
            CloudSyncState.Disabled
        } else if (loaded.token != null) {
            CloudSyncState.Synced(serverUrl, username, lastSyncAt)
        } else {
            CloudSyncState.SignedOut(serverUrl)
        }
    }

    /** 认证失败时：只有当前没有有效会话才把状态显示成未登录；已有会话就不动状态，避免误导。 */
    private fun onAuthFailure(displayUrl: String) {
        if (token == null && transport !is UnavailableCloudTransport) {
            _state.value = CloudSyncState.SignedOut(displayUrl)
        }
    }

    private fun persist() {
        val snapshot = PersistedCloudState(
            serverUrl = serverUrl,
            username = username,
            token = token,
            cursor = cursor,
            lastSyncAt = lastSyncAt,
            boundAccount = boundAccount,
            dirty = dirty.mapValues { (_, entries) -> LinkedHashMap(entries) },
        )
        try {
            stateStore.write(snapshot.toJson())
        } catch (e: Exception) {
            // 状态落盘失败不应打断本地编辑（本地仓库的写入已经完成）。
        }
    }

    /**
     * 标记一条本地记录为待推送（本地编辑后调用；包装仓库会自动调用）。
     *
     * @param deleted 本地已删除该记录，下次同步推送 tombstone。
     * @param updatedAt 变更时间（毫秒）；tombstone 直接使用它。
     */
    fun markDirty(
        kind: CloudRecordKind,
        key: String,
        deleted: Boolean = false,
        updatedAt: Long = nowMillis(),
    ) {
        if (key.isEmpty()) return
        dirty.getOrPut(kind) { LinkedHashMap() }[key] = CloudDirtyEntry(deleted = deleted, updatedAt = updatedAt)
        persist()
    }

    // ------------------------------------------------------------------ 认证

    suspend fun register(serverUrl: String, username: String, password: String): CloudSyncResult =
        authenticate(
            path = "/api/v1/auth/register",
            rawServerUrl = serverUrl,
            username = username,
            password = password,
            fallback = "注册失败",
        )

    suspend fun login(serverUrl: String, username: String, password: String): CloudSyncResult =
        authenticate(
            path = "/api/v1/auth/login",
            rawServerUrl = serverUrl,
            username = username,
            password = password,
            fallback = "登录失败",
        )

    private suspend fun authenticate(
        path: String,
        rawServerUrl: String,
        username: String,
        password: String,
        fallback: String,
    ): CloudSyncResult {
        val normalized = normalizeServerUrl(rawServerUrl)
        if (normalized == null) {
            val message = "服务器地址无效，请填写以 http:// 或 https:// 开头的地址"
            onAuthFailure(this.serverUrl)
            return CloudSyncResult(ok = false, message = message)
        }

        val body = buildJsonObject {
            put("username", username)
            put("password", password)
        }.toJsonString()

        val response = try {
            transport.send(
                CloudHttpRequest(
                    method = "POST",
                    url = normalized + path,
                    headers = baseHeaders(),
                    body = body,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = e.message?.takeIf { it.isNotBlank() } ?: fallback
            onAuthFailure(normalized)
            return CloudSyncResult(ok = false, message = message)
        }

        if (response.status !in 200..299) {
            val message = extractErrorMessage(response, fallback)
            onAuthFailure(normalized)
            return CloudSyncResult(ok = false, message = message)
        }

        val session = try {
            val root = Json.parse(response.body).asObject()
            val newToken = root.stringOrNull("token")?.takeIf { it.isNotBlank() }
                ?: throw CloudFormatException("登录响应缺少 token")
            val newUsername = root.objOrNull("user")?.stringOrNull("username")?.takeIf { it.isNotBlank() }
                ?: username
            newToken to newUsername
        } catch (e: CloudFormatException) {
            val message = "服务器响应格式错误：${e.message}"
            onAuthFailure(normalized)
            return CloudSyncResult(ok = false, message = message)
        }

        // 认证成功：切换会话，重置游标与脏集合。
        // 首次登录（从未绑定过账号）或同一账号重新登录：把现有本地资料全部标脏（首次同步即备份）。
        // 换成另一个账号登录：不批量标脏，避免把上一个账号留在本机的资料传到新账号的云端。
        mutex.withLock {
            val accountKey = normalized + "\n" + session.second
            val previousAccount = boundAccount
            this.serverUrl = normalized
            this.username = session.second
            this.token = session.first
            this.cursor = 0L
            this.lastSyncAt = 0L
            this.boundAccount = accountKey
            dirty.clear()
            if (previousAccount == null || previousAccount == accountKey) {
                markAllLocalDirty()
            }
            persist()
        }
        return syncNow()
    }

    private suspend fun markAllLocalDirty() {
        // 首次启动自带的演示内容（SampleNotes / SampleWiki / SampleTopics）不是用户数据，
        // 不上传到云端；用户改过的演示记录与示例不再相等，会正常上传。
        val sampleNotes = SampleNotes
        val samplePages = SampleWiki.pages()
        val sampleSources = SampleWiki.sources()
        val sampleTopics = SampleTopics
        notes.observeNotes().first().filterNot { note -> sampleNotes.any { it == note } }.forEach { note ->
            dirty.getOrPut(CloudRecordKind.Notes) { LinkedHashMap() }[note.id] =
                CloudDirtyEntry(deleted = false, updatedAt = note.updatedAt)
        }
        wiki.observePages().value.filterNot { page -> samplePages.any { it == page } }.forEach { page ->
            dirty.getOrPut(CloudRecordKind.Pages) { LinkedHashMap() }[page.path] =
                CloudDirtyEntry(deleted = false, updatedAt = page.updatedAt)
        }
        wiki.observeSources().value.filterNot { source -> sampleSources.any { it == source } }.forEach { source ->
            dirty.getOrPut(CloudRecordKind.Sources) { LinkedHashMap() }[source.id] =
                CloudDirtyEntry(deleted = false, updatedAt = source.updatedAt)
        }
        topics.observeTopics().first().filterNot { topic -> sampleTopics.any { it == topic } }.forEach { topic ->
            dirty.getOrPut(CloudRecordKind.Topics) { LinkedHashMap() }[topic.id] =
                CloudDirtyEntry(deleted = false, updatedAt = maxOf(topic.lastUsedAt, topic.createdAt))
        }
    }

    /** 退出登录：尽力通知服务端吊销 token（失败忽略），清掉 token / 游标 / 脏集合，状态回到未登录。 */
    suspend fun logout(): CloudSyncResult = mutex.withLock {
        val currentToken = token
        val url = serverUrl
        if (!currentToken.isNullOrBlank() && url.isNotBlank()) {
            try {
                transport.send(
                    CloudHttpRequest(
                        method = "POST",
                        url = "$url/api/v1/auth/logout",
                        headers = baseHeaders(currentToken),
                        body = "{}",
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // best effort
            }
        }
        token = null
        cursor = 0L
        dirty.clear()
        _state.value = CloudSyncState.SignedOut(url)
        persist()
        CloudSyncResult(ok = true)
    }

    // ------------------------------------------------------------------ 同步

    /**
     * 推脏记录 → 应用冲突 → 按游标拉取直到没有更多。由 [Mutex] 串行。
     *
     * 没有 token 时返回 `ok=false, message="未登录"`，状态保持 [CloudSyncState.SignedOut]。
     */
    suspend fun syncNow(): CloudSyncResult = mutex.withLock {
        val currentToken = token
        val url = serverUrl
        val name = username
        if (currentToken.isNullOrBlank()) {
            _state.value = CloudSyncState.SignedOut(url)
            return@withLock CloudSyncResult(ok = false, message = "未登录")
        }

        _busy.value = true
        _state.value = CloudSyncState.Syncing(url, name)
        var pushed = 0
        var pulled = 0
        var conflicts = 0
        try {
            // 1) 推送：对脏集合做快照（同步期间的新编辑留给下一次同步，不会丢）。
            val snapshot = snapshotDirty()
            val items = snapshot.mapNotNull { ref -> buildPushItem(ref) }
            var index = 0
            while (index < items.size) {
                val batch = items.subList(index, minOf(index + MAX_PUSH_CHANGES, items.size))
                val outcome = pushBatch(url, currentToken, batch)
                pushed += outcome.applied
                conflicts += outcome.conflictCount
                index += batch.size
                persist()
            }

            // 2) 拉取：循环直到 hasMore=false。
            var pages = 0
            while (true) {
                val page = pullOnce(url, currentToken, cursor)
                applyPullPage(page)
                pulled += page.recordCount
                val previousCursor = cursor
                // 以响应游标为准推进；服务端异常返回更小的游标时不倒退，避免死循环。
                if (page.cursor > cursor) cursor = page.cursor
                persist()
                pages++
                if (!page.hasMore) break
                if (cursor <= previousCursor) break // 服务端说还有但游标没动：止损，避免无限循环
                if (pages >= MAX_PULL_PAGES_PER_SYNC) break
            }

            val now = nowMillis()
            lastSyncAt = now
            _state.value = CloudSyncState.Synced(url, name, now)
            persist()
            CloudSyncResult(
                ok = true,
                pushed = pushed,
                pulled = pulled,
                conflicts = conflicts,
                message = "已同步：上传 $pushed，下载 $pulled，冲突 $conflicts",
            )
        } catch (e: CancellationException) {
            // 取消时不能把状态留在 Syncing（界面会一直显示“正在同步”且没有操作按钮）。
            _state.value = if (token != null) {
                CloudSyncState.Synced(url, name, lastSyncAt)
            } else {
                CloudSyncState.SignedOut(url)
            }
            throw e
        } catch (e: UnauthorizedSignal) {
            token = null
            _state.value = CloudSyncState.SignedOut(url)
            persist()
            CloudSyncResult(
                ok = false,
                pushed = pushed,
                pulled = pulled,
                conflicts = conflicts,
                message = "登录已过期，请重新登录",
            )
        } catch (e: Exception) {
            val message = e.message?.takeIf { it.isNotBlank() } ?: "同步失败"
            _state.value = CloudSyncState.Failed(url, name.ifBlank { null }, message)
            persist()
            CloudSyncResult(
                ok = false,
                pushed = pushed,
                pulled = pulled,
                conflicts = conflicts,
                message = message,
            )
        } finally {
            _busy.value = false
        }
    }

    // ------------------------------------------------------------------ 包装仓库

    /** 包装笔记仓库：写/删先落本地，再标脏。读与 Flow 原样透传。 */
    fun wrapNotes(delegate: NoteRepository): NoteRepository = DirtyNoteRepository(delegate)

    /** 包装维基仓库：writePage/upsertPage/setPageTopic/deletePage/upsertSource/deleteSource 标脏。 */
    fun wrapWiki(delegate: WikiRepository): WikiRepository = DirtyWikiRepository(delegate)

    /** 包装知识网络仓库：ensure/rename/delete/markUsed 标脏。 */
    fun wrapTopics(delegate: TopicRepository): TopicRepository = DirtyTopicRepository(delegate)

    private inner class DirtyNoteRepository(private val delegate: NoteRepository) : NoteRepository {
        override fun observeNotes(): Flow<List<Note>> = delegate.observeNotes()

        override suspend fun get(id: String): Note? = delegate.get(id)

        override suspend fun upsert(note: Note) {
            delegate.upsert(note)
            markDirty(CloudRecordKind.Notes, note.id, deleted = false, updatedAt = nowMillis())
        }

        override suspend fun delete(id: String) {
            delegate.delete(id)
            markDirty(CloudRecordKind.Notes, id, deleted = true, updatedAt = nowMillis())
        }
    }

    private inner class DirtyWikiRepository(private val delegate: WikiRepository) : WikiRepository {
        override fun observePages(): StateFlow<List<WikiPage>> = delegate.observePages()

        override fun observeSources(): StateFlow<List<SourceDocument>> = delegate.observeSources()

        override fun observeGraph(): StateFlow<WikiGraph> = delegate.observeGraph()

        override suspend fun getPage(path: String): WikiPage? = delegate.getPage(path)

        override suspend fun writePage(path: String, content: String) {
            val before = nowMillis()
            delegate.writePage(path, content)
            val page = delegate.getPage(path)
            val ts = maxOf(before, page?.updatedAt ?: 0L)
            if (page != null) {
                // 仓库实现里 writePage 已经把 updatedAt 设为当前时间；这里沿用记录自身的时间戳。
                markDirty(CloudRecordKind.Pages, path, deleted = false, updatedAt = ts)
            }
        }

        override suspend fun upsertPage(page: WikiPage) {
            delegate.upsertPage(page)
            markDirty(CloudRecordKind.Pages, page.path, deleted = false, updatedAt = nowMillis())
        }

        override suspend fun setPageTopic(path: String, topicId: String?) {
            val ts = nowMillis()
            delegate.setPageTopic(path, topicId)
            val updated = delegate.getPage(path)
            if (updated != null) {
                // 仓库实现只改 topicId、不动 updatedAt；这里把 updatedAt 提到 ts，
                // 否则 push 出去的旧时间戳会被服务端判成冲突（云端版本胜出，话题归属丢失）。
                if (updated.updatedAt < ts) {
                    delegate.upsertPage(updated.copy(updatedAt = ts))
                }
                markDirty(CloudRecordKind.Pages, path, deleted = false, updatedAt = ts)
            }
        }

        override suspend fun deletePage(path: String) {
            delegate.deletePage(path)
            markDirty(CloudRecordKind.Pages, path, deleted = true, updatedAt = nowMillis())
        }

        override suspend fun upsertSource(source: SourceDocument) {
            delegate.upsertSource(source)
            markDirty(CloudRecordKind.Sources, source.id, deleted = false, updatedAt = nowMillis())
        }

        override suspend fun deleteSource(id: String) {
            delegate.deleteSource(id)
            markDirty(CloudRecordKind.Sources, id, deleted = true, updatedAt = nowMillis())
        }

        override fun lint(): List<LintFinding> = delegate.lint()

        override fun search(query: String, scope: SearchScope, annotatedOnly: Boolean): List<SearchHit> =
            delegate.search(query, scope, annotatedOnly)
    }

    private inner class DirtyTopicRepository(private val delegate: TopicRepository) : TopicRepository {
        override fun observeTopics(): Flow<List<Topic>> = delegate.observeTopics()

        override suspend fun upsert(topic: Topic) {
            delegate.upsert(topic)
            markDirty(
                CloudRecordKind.Topics,
                topic.id,
                deleted = false,
                updatedAt = maxOf(topic.lastUsedAt, topic.createdAt),
            )
        }

        override suspend fun ensure(name: String, description: String): Topic {
            val existingIds = delegate.observeTopics().first().map { it.id }.toSet()
            val topic = delegate.ensure(name, description)
            if (topic.id !in existingIds) {
                // 新建：createdAt 就是现在，push 时 updatedAt = max(脏时间, lastUsedAt, createdAt)。
                markDirty(
                    CloudRecordKind.Topics,
                    topic.id,
                    deleted = false,
                    updatedAt = maxOf(topic.lastUsedAt, topic.createdAt),
                )
            }
            return topic
        }

        override suspend fun rename(id: String, name: String) {
            delegate.rename(id, name)
            val updated = delegate.observeTopics().first().firstOrNull { it.id == id }
            if (updated != null) {
                markDirty(CloudRecordKind.Topics, id, deleted = false, updatedAt = nowMillis())
            }
        }

        override suspend fun delete(id: String) {
            delegate.delete(id)
            markDirty(CloudRecordKind.Topics, id, deleted = true, updatedAt = nowMillis())
        }

        override suspend fun markUsed(id: String) {
            val ts = nowMillis()
            delegate.markUsed(id)
            val updated = delegate.observeTopics().first().firstOrNull { it.id == id }
            if (updated != null) {
                // push 时取 max(脏时间, lastUsedAt, createdAt)，markUsed 会把 lastUsedAt 设为当前时间。
                markDirty(CloudRecordKind.Topics, id, deleted = false, updatedAt = ts)
            }
        }
    }

    // ------------------------------------------------------------------ 推送

    private data class DirtyRef(
        val kind: CloudRecordKind,
        val key: String,
        val entry: CloudDirtyEntry,
    )

    private data class PushItem(
        val kind: CloudRecordKind,
        val key: String,
        val entry: CloudDirtyEntry,
        val record: JsonObject,
    )

    private data class PushOutcome(
        val applied: Int,
        val conflictCount: Int,
    )

    private fun snapshotDirty(): List<DirtyRef> {
        val result = ArrayList<DirtyRef>()
        for (kind in CloudRecordKind.entries) {
            val entries = dirty[kind] ?: continue
            for ((key, entry) in entries) {
                result.add(DirtyRef(kind, key, entry))
            }
        }
        return result
    }

    private suspend fun buildPushItem(ref: DirtyRef): PushItem? {
        val record: JsonObject? = when (ref.kind) {
            CloudRecordKind.Notes -> notes.observeNotes().first()
                .firstOrNull { it.id == ref.key }
                ?.let { noteJson(it) }

            CloudRecordKind.Pages -> wiki.observePages().value
                .firstOrNull { it.path == ref.key }
                ?.let { pageJson(it) }

            CloudRecordKind.Sources -> wiki.observeSources().value
                .firstOrNull { it.id == ref.key }
                ?.let { sourceJson(it) }

            CloudRecordKind.Topics -> topics.observeTopics().first()
                .firstOrNull { it.id == ref.key }
                ?.let { topic ->
                    val updatedAt = maxOf(ref.entry.updatedAt, topic.lastUsedAt, topic.createdAt)
                    topicJson(topic, updatedAt)
                }
        }
        // 本地记录存在且不是删除标记 → 推送完整记录；否则推送 tombstone。
        if (record != null && !ref.entry.deleted) {
            return PushItem(ref.kind, ref.key, ref.entry, record)
        }
        return PushItem(ref.kind, ref.key, ref.entry, tombstoneJson(ref.kind, ref.key, ref.entry.updatedAt))
    }

    private suspend fun pushBatch(url: String, token: String, batch: List<PushItem>): PushOutcome {
        val body = buildJsonObject {
            putObject("changes") {
                for (kind in CloudRecordKind.entries) {
                    putArray(kindName(kind)) {
                        for (item in batch) {
                            if (item.kind == kind) add(item.record)
                        }
                    }
                }
            }
        }.toJsonString()

        val response = sendSync(
            request = CloudHttpRequest(
                method = "POST",
                url = "$url/api/v1/sync/push",
                headers = baseHeaders(token),
                body = body,
            )
        )
        val root = parseResponseObject(response)
        val applied = root.longOrNull("applied")?.toInt() ?: 0
        val conflictsObj = root.objOrNull("conflicts")
        val sentByKey = batch.associateBy { it.kind to it.key }
        val conflictKeys = HashSet<Pair<CloudRecordKind, String>>()
        var conflictCount = 0

        if (conflictsObj != null) {
            for (kind in CloudRecordKind.entries) {
                val array = conflictsObj.arrayOrEmpty(kindName(kind))
                for (raw in array.items) {
                    val obj = raw.asObject()
                    val key = recordKey(kind, obj)
                    conflictKeys.add(kind to key)
                    conflictCount++
                    val sent = sentByKey[kind to key]
                    val current = dirty[kind]?.get(key)
                    // 冲突记录是服务端胜出的版本：覆盖本地并清脏。
                    // 若推送期间本地又改了这条记录（脏标记已变），保留新的本地修改，下一次同步再推。
                    if (sent == null || current == sent.entry) {
                        applyRecord(kind, obj)
                        if (current != null) clearDirtyIfMatches(kind, key, current)
                    }
                }
            }
        }

        // 已发送且未冲突的脏记录清脏（幂等 no-op 也清，因为服务端已有相同内容）。
        for (item in batch) {
            if ((item.kind to item.key) in conflictKeys) continue
            clearDirtyIfMatches(item.kind, item.key, item.entry)
        }
        return PushOutcome(applied = applied, conflictCount = conflictCount)
    }

    private fun clearDirtyIfMatches(kind: CloudRecordKind, key: String, expected: CloudDirtyEntry) {
        val entries = dirty[kind] ?: return
        if (entries[key] == expected) {
            entries.remove(key)
            if (entries.isEmpty()) dirty.remove(kind)
        }
    }

    // ------------------------------------------------------------------ 拉取

    private data class PullPage(
        val cursor: Long,
        val hasMore: Boolean,
        val notes: List<JsonObject>,
        val pages: List<JsonObject>,
        val sources: List<JsonObject>,
        val topics: List<JsonObject>,
    ) {
        val recordCount: Int get() = notes.size + pages.size + sources.size + topics.size
    }

    private suspend fun pullOnce(url: String, token: String, since: Long): PullPage {
        val response = sendSync(
            request = CloudHttpRequest(
                method = "GET",
                url = "$url/api/v1/sync/pull?since=$since&limit=$PULL_LIMIT",
                headers = baseHeaders(token),
            )
        )
        val root = parseResponseObject(response)
        return PullPage(
            cursor = root.longOrNull("cursor") ?: since,
            hasMore = root.bool("hasMore", false),
            notes = root.arrayOrEmpty("notes").asObjectList(),
            pages = root.arrayOrEmpty("pages").asObjectList(),
            sources = root.arrayOrEmpty("sources").asObjectList(),
            topics = root.arrayOrEmpty("topics").asObjectList(),
        )
    }

    private suspend fun applyPullPage(page: PullPage) {
        // 先 topic（页面要引用 topicId），再 page/source，最后 note。
        for (obj in page.topics) applyRecord(CloudRecordKind.Topics, obj, fromPull = true)
        for (obj in page.pages) applyRecord(CloudRecordKind.Pages, obj, fromPull = true)
        for (obj in page.sources) applyRecord(CloudRecordKind.Sources, obj, fromPull = true)
        for (obj in page.notes) applyRecord(CloudRecordKind.Notes, obj, fromPull = true)
    }

    /**
     * 把一条远端（或冲突）记录写到**原始**仓库；不标脏。deleted=true 时删除本地记录。
     *
     * [fromPull] 为 true 时按 LWW 与本地待推送的脏记录比较：
     * 本地脏记录比远端新 → 跳过（本地修改会在下一次推送上传，不能被旧快照盖掉）；
     * 远端时间相等或更新 → 应用远端并清掉这条脏记录（服务端赢平局）。
     * 冲突覆盖（fromPull=false）在调用前已判断过脏记录是否变化，这里不再重复比较。
     */
    private suspend fun applyRecord(kind: CloudRecordKind, obj: JsonObject, fromPull: Boolean = false) {
        val deleted = obj.bool("deleted", false)
        if (fromPull) {
            val key = recordKey(kind, obj)
            val remoteTs = obj.longOrNull("updatedAt") ?: 0L
            val pending = dirty[kind]?.get(key)
            if (pending != null && pending.updatedAt > remoteTs) return
            // 远端版本胜出：应用后清掉这条脏记录。
            applyRecordNow(kind, deleted, obj)
            val after = dirty[kind]?.get(key) ?: return
            if (after == pending) clearDirtyIfMatches(kind, key, after)
            return
        }
        applyRecordNow(kind, deleted, obj)
    }

    private suspend fun applyRecordNow(kind: CloudRecordKind, deleted: Boolean, obj: JsonObject) {
        when (kind) {
            CloudRecordKind.Notes -> {
                val id = obj.string("id")
                if (deleted) notes.delete(id) else notes.upsert(parseNote(obj))
            }

            CloudRecordKind.Pages -> {
                val path = obj.string("path")
                if (deleted) wiki.deletePage(path) else wiki.upsertPage(parsePage(obj))
            }

            CloudRecordKind.Sources -> {
                val id = obj.string("id")
                if (deleted) wiki.deleteSource(id) else wiki.upsertSource(parseSource(obj))
            }

            CloudRecordKind.Topics -> {
                val id = obj.string("id")
                if (deleted) topics.delete(id) else topics.upsert(parseTopic(obj))
            }
        }
    }

    // ------------------------------------------------------------------ HTTP 辅助

    private suspend fun sendSync(request: CloudHttpRequest): CloudHttpResponse {
        val response = try {
            transport.send(request)
        } catch (e: CancellationException) {
            throw e
        } catch (e: CloudTransportException) {
            throw e
        } catch (e: Exception) {
            throw CloudTransportException(e.message?.takeIf { it.isNotBlank() } ?: "网络错误", e)
        }
        if (response.status == 401) throw UnauthorizedSignal()
        if (response.status !in 200..299) {
            throw CloudTransportException(extractErrorMessage(response, "请求失败"))
        }
        return response
    }

    private fun parseResponseObject(response: CloudHttpResponse): JsonObject {
        try {
            return Json.parse(response.body).asObject()
        } catch (e: CloudFormatException) {
            throw CloudFormatException("服务器响应格式错误：${e.message}", e)
        }
    }

    private fun baseHeaders(token: String? = null): Map<String, String> {
        val headers = LinkedHashMap<String, String>()
        headers["Accept"] = "application/json"
        headers["Content-Type"] = "application/json; charset=utf-8"
        if (token != null) headers["Authorization"] = "Bearer $token"
        return headers
    }

    // ------------------------------------------------------------------ 记录编解码

    private fun noteJson(note: Note): JsonObject = buildJsonObject {
        put("id", note.id)
        put("title", note.title)
        put("content", note.content)
        putArray("tags") { note.tags.forEach { add(it) } }
        put("updatedAt", note.updatedAt)
        put("deleted", false)
    }

    private fun pageJson(page: WikiPage): JsonObject = buildJsonObject {
        put("path", page.path)
        put("title", page.title)
        put("description", page.description)
        put("date", page.date)
        putArray("tags") { page.tags.forEach { add(it) } }
        put("body", page.body)
        put("hasFrontmatter", page.hasFrontmatter)
        put("topicId", page.topicId)
        put("updatedAt", page.updatedAt)
        put("deleted", false)
    }

    private fun sourceJson(source: SourceDocument): JsonObject = buildJsonObject {
        put("id", source.id)
        put("filename", source.filename)
        put("fileType", source.fileType)
        put("pageCount", source.pageCount)
        put("content", source.content)
        put("annotationsText", source.annotationsText)
        putArray("tags") { source.tags.forEach { add(it) } }
        put("updatedAt", source.updatedAt)
        put("deleted", false)
    }

    private fun topicJson(topic: Topic, updatedAt: Long): JsonObject = buildJsonObject {
        put("id", topic.id)
        put("name", topic.name)
        put("description", topic.description)
        put("createdAt", topic.createdAt)
        put("lastUsedAt", topic.lastUsedAt)
        put("updatedAt", updatedAt)
        put("deleted", false)
    }

    private fun tombstoneJson(kind: CloudRecordKind, key: String, updatedAt: Long): JsonObject = buildJsonObject {
        put(keyFieldName(kind), key)
        put("updatedAt", updatedAt)
        put("deleted", true)
    }

    private fun parseNote(obj: JsonObject): Note = Note(
        id = obj.string("id"),
        title = obj.stringOrNull("title").orEmpty(),
        content = obj.stringOrNull("content").orEmpty(),
        updatedAt = obj.long("updatedAt"),
        tags = obj.arrayOrEmpty("tags").asStringList(),
    )

    private fun parsePage(obj: JsonObject): WikiPage = WikiPage(
        path = obj.string("path"),
        title = obj.stringOrNull("title").orEmpty(),
        description = obj.stringOrNull("description").orEmpty(),
        date = obj.stringOrNull("date").orEmpty(),
        tags = obj.arrayOrEmpty("tags").asStringList(),
        body = obj.stringOrNull("body").orEmpty(),
        updatedAt = obj.long("updatedAt"),
        hasFrontmatter = obj.bool("hasFrontmatter", false),
        topicId = obj.stringOrNull("topicId"),
    )

    private fun parseSource(obj: JsonObject): SourceDocument = SourceDocument(
        id = obj.string("id"),
        filename = obj.stringOrNull("filename").orEmpty(),
        fileType = obj.stringOrNull("fileType").orEmpty(),
        pageCount = (obj.longOrNull("pageCount") ?: 0L).toInt(),
        content = obj.stringOrNull("content").orEmpty(),
        annotationsText = obj.stringOrNull("annotationsText").orEmpty(),
        tags = obj.arrayOrEmpty("tags").asStringList(),
        updatedAt = obj.long("updatedAt"),
    )

    private fun parseTopic(obj: JsonObject): Topic = Topic(
        id = obj.string("id"),
        name = obj.string("name"),
        description = obj.stringOrNull("description").orEmpty(),
        createdAt = obj.longOrNull("createdAt") ?: 0L,
        lastUsedAt = obj.longOrNull("lastUsedAt") ?: 0L,
    )

    private fun recordKey(kind: CloudRecordKind, obj: JsonObject): String = obj.string(keyFieldName(kind))

    private fun keyFieldName(kind: CloudRecordKind): String =
        if (kind == CloudRecordKind.Pages) "path" else "id"

    private fun kindName(kind: CloudRecordKind): String = when (kind) {
        CloudRecordKind.Notes -> "notes"
        CloudRecordKind.Pages -> "pages"
        CloudRecordKind.Sources -> "sources"
        CloudRecordKind.Topics -> "topics"
    }

    private class UnauthorizedSignal : Exception("unauthorized")

    companion object {
        /** 协议 §4.2：单次 push 最多 1000 条。 */
        const val MAX_PUSH_CHANGES = 1000

        /** 协议 §4.1：默认页大小 500。 */
        const val PULL_LIMIT = 500

        /** 单次 syncNow 的拉取页数上限（防服务端异常时无限循环）。 */
        const val MAX_PULL_PAGES_PER_SYNC = 10_000
    }
}

// ------------------------------------------------------------------ 顶层工具（internal，便于单测）

/**
 * 规范化服务器地址：去首尾空白、去尾部 `/`；必须以 `http://` 或 `https://` 开头且带主机名。
 * 不合法返回 null（不自动补协议前缀）。
 */
internal fun normalizeServerUrl(input: String): String? {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) return null
    val lower = trimmed.lowercase()
    if (!lower.startsWith("http://") && !lower.startsWith("https://")) return null
    var url = trimmed
    while (url.endsWith("/")) url = url.dropLast(1)
    val schemeLen = if (url.lowercase().startsWith("https://")) 8 else 7
    if (url.length <= schemeLen) return null
    if (url.any { it.isWhitespace() }) return null
    return url
}

/**
 * 从错误响应 `{ "error": { "code", "message" } }` 中提取给用户看的文案。
 * 已知的协议错误码映射成中文提示；未知错误码优先用服务端给的 message。
 */
internal fun extractErrorMessage(response: CloudHttpResponse, fallback: String): String {
    val root = try {
        Json.parse(response.body).asObject()
    } catch (e: Exception) {
        null
    }
    val error = root?.objOrNull("error")
    val code = error?.stringOrNull("code")?.takeIf { it.isNotBlank() }
    val serverMessage = error?.stringOrNull("message")?.takeIf { it.isNotBlank() }
    val friendly = when (code) {
        "invalid_credentials" -> "用户名或密码错误"
        "username_taken" -> "用户名已被占用"
        "too_many_attempts" -> "尝试次数过多，请稍后再试"
        "invalid_request" -> "请求参数不合法"
        "invalid_record" -> "同步数据格式无效"
        "too_many_changes" -> "单次变更过多，请稍后再试"
        "payload_too_large" -> "数据量过大，无法上传"
        "unauthorized" -> "登录已过期，请重新登录"
        "forbidden" -> "没有权限执行此操作"
        "not_found" -> "请求的接口不存在"
        "internal_error" -> "服务器内部错误，请稍后再试"
        else -> null
    }
    return friendly ?: serverMessage ?: "$fallback（HTTP ${response.status}）"
}

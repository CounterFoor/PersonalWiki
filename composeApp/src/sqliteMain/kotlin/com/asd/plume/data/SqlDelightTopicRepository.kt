package com.asd.plume.data

import app.cash.sqldelight.db.SqlDriver
import com.asd.plume.db.PlumeDb
import com.asd.plume.domain.Topic
import com.asd.plume.domain.TopicRepository
import com.asd.plume.platform.nowMillis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** SQLDelight 实现：Android / iOS / Desktop 共用（鸿蒙用自己的文件存储）。 */
class SqlDelightTopicRepository(driver: SqlDriver) : TopicRepository {

    private val queries = PlumeDb(driver).topicQueries
    private val topics = MutableStateFlow<List<Topic>>(emptyList())

    init {
        seedIfEmpty()
        topics.value = readAll()
    }

    override fun observeTopics(): Flow<List<Topic>> = topics.asStateFlow()

    override suspend fun ensure(name: String, description: String): Topic = withContext(Dispatchers.Default) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "知识网络名不能为空" }
        queries.selectByName(trimmed).executeAsOneOrNull()?.toDomain()?.let { return@withContext it }
        val now = nowMillis()
        val topic = Topic(id = "topic-$now", name = trimmed, description = description.trim(), createdAt = now)
        queries.insertOrReplace(topic.id, topic.name, topic.description, topic.createdAt)
        topics.value = readAll()
        topic
    }

    override suspend fun rename(id: String, name: String) = withContext(Dispatchers.Default) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return@withContext
        val existing = readAll().firstOrNull { it.id == id } ?: return@withContext
        // 用 UPDATE 而不是 INSERT OR REPLACE：改名不能把最近使用时间重置为 0
        queries.rename(trimmed, existing.id)
        topics.value = readAll()
    }

    override suspend fun delete(id: String) = withContext(Dispatchers.Default) {
        queries.deleteById(id)
        topics.value = readAll()
    }

    override suspend fun markUsed(id: String) = withContext(Dispatchers.Default) {
        queries.markUsed(nowMillis(), id)
        topics.value = readAll()
    }

    override suspend fun upsert(topic: Topic) = withContext(Dispatchers.Default) {
        // 以传入记录为准整体覆盖 5 列（含 last_used_at）：同 id 替换；
        // 不同 id 但同名的旧记录先删掉（表上有 name 唯一索引），与内存实现保持一致。
        queries.deleteByNameExcept(topic.name, topic.id)
        queries.upsertExact(topic.id, topic.name, topic.description, topic.createdAt, topic.lastUsedAt)
        topics.value = readAll()
    }

    private fun readAll(): List<Topic> = queries.selectAll().executeAsList().map { it.toDomain() }

    private fun seedIfEmpty() {
        if (queries.countAll().executeAsOne() > 0L) return
        SampleTopics.forEach { queries.insertOrReplace(it.id, it.name, it.description, it.createdAt) }
    }
}

private fun com.asd.plume.db.Topic.toDomain(): Topic =
    Topic(
        id = id,
        name = name,
        description = description,
        createdAt = created_at,
        lastUsedAt = last_used_at
    )

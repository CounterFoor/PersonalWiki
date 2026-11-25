package com.personalwiki.data

import app.cash.sqldelight.db.SqlDriver
import com.personalwiki.db.PersonalWikiDb
import com.personalwiki.domain.Topic
import com.personalwiki.domain.TopicRepository
import com.personalwiki.platform.nowMillis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** SQLDelight 实现：Android / iOS / Desktop 共用（鸿蒙用自己的文件存储）。 */
class SqlDelightTopicRepository(driver: SqlDriver) : TopicRepository {

    private val queries = PersonalWikiDb(driver).topicQueries
    private val topics = MutableStateFlow<List<Topic>>(emptyList())

    init {
        seedIfEmpty()
        topics.value = readAll()
    }

    override fun observeTopics(): Flow<List<Topic>> = topics.asStateFlow()

    override suspend fun ensure(name: String): Topic = withContext(Dispatchers.Default) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "话题名不能为空" }
        queries.selectByName(trimmed).executeAsOneOrNull()?.toDomain()?.let { return@withContext it }
        val topic = Topic(id = "topic-${nowMillis()}", name = trimmed, createdAt = nowMillis())
        queries.insertOrReplace(topic.id, topic.name, topic.createdAt)
        topics.value = readAll()
        topic
    }

    override suspend fun rename(id: String, name: String) = withContext(Dispatchers.Default) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return@withContext
        val existing = readAll().firstOrNull { it.id == id } ?: return@withContext
        queries.insertOrReplace(existing.id, trimmed, existing.createdAt)
        topics.value = readAll()
    }

    override suspend fun delete(id: String) = withContext(Dispatchers.Default) {
        queries.deleteById(id)
        topics.value = readAll()
    }

    private fun readAll(): List<Topic> = queries.selectAll().executeAsList().map { it.toDomain() }

    private fun seedIfEmpty() {
        if (queries.countAll().executeAsOne() > 0L) return
        SampleTopics.forEach { queries.insertOrReplace(it.id, it.name, it.createdAt) }
    }
}

private fun com.personalwiki.db.Topic.toDomain(): Topic = Topic(id = id, name = name, createdAt = created_at)

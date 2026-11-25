package com.personalwiki.data

import com.personalwiki.domain.Topic
import com.personalwiki.domain.TopicRepository
import com.personalwiki.platform.nowMillis
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** 内存实现：鸿蒙在接入本地持久化之前、以及桌面预览会用到。 */
class InMemoryTopicRepository(
    initialTopics: List<Topic> = SampleTopics
) : TopicRepository {

    private val topics = MutableStateFlow(initialTopics.sortedBy { it.name })

    override fun observeTopics(): Flow<List<Topic>> = topics.asStateFlow()

    override suspend fun ensure(name: String): Topic {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "话题名不能为空" }
        topics.value.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }?.let { return it }
        val topic = Topic(id = "topic-${nowMillis()}", name = trimmed, createdAt = nowMillis())
        topics.update { (it + topic).sortedBy { item -> item.name } }
        return topic
    }

    override suspend fun rename(id: String, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        topics.update { list -> list.map { if (it.id == id) it.copy(name = trimmed) else it } }
    }

    override suspend fun delete(id: String) {
        topics.update { list -> list.filterNot { it.id == id } }
    }
}

/** 首次启动的默认话题，避免用户面对空列表。 */
val SampleTopics: List<Topic> = listOf(
    Topic(id = "topic-method", name = "方法", createdAt = 1_760_000_000_000L),
    Topic(id = "topic-practice", name = "实践", createdAt = 1_760_000_000_000L),
    Topic(id = "topic-reading", name = "阅读", createdAt = 1_760_000_000_000L)
)

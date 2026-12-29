package com.asd.plume.data

import com.asd.plume.domain.Topic
import com.asd.plume.domain.TopicRepository
import com.asd.plume.platform.nowMillis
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

    override suspend fun ensure(name: String, description: String): Topic {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "知识网络名不能为空" }
        topics.value.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }?.let { return it }
        val now = nowMillis()
        val topic = Topic(
            id = "topic-$now",
            name = trimmed,
            description = description.trim(),
            createdAt = now
        )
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

    override suspend fun markUsed(id: String) {
        val now = nowMillis()
        topics.update { list -> list.map { if (it.id == id) it.copy(lastUsedAt = now) else it } }
    }

    override suspend fun upsert(topic: Topic) {
        // 以传入记录为准整体覆盖：同 id 替换；不同 id 但同名（忽略大小写，与 ensure 一致）的旧记录移除。
        topics.update { list ->
            val others = list.filter { it.id != topic.id && !it.name.equals(topic.name, ignoreCase = true) }
            (others + topic).sortedBy { it.name }
        }
    }
}

/** 首次启动的默认知识网络，避免用户面对空列表。 */
val SampleTopics: List<Topic> = listOf(
    Topic(id = "topic-method", name = "学习方法论", description = "把信息变成可复用知识的方法", createdAt = 1_760_000_000_000L),
    Topic(id = "topic-practice", name = "日常实践", description = "每周回顾与行动落地", createdAt = 1_760_000_000_000L),
    Topic(id = "topic-reading", name = "阅读笔记", description = "读过的书与文章", createdAt = 1_760_000_000_000L)
)

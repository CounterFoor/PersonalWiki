package com.asd.plume.ui.wiki

import com.asd.plume.domain.Topic
import com.asd.plume.wiki.WikiPage
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 「最近使用的三个网络」排序是百科页第一行 chips 的数据来源。
 *
 * 用户反馈过两个交互问题，这里用纯函数测试把行为钉住：
 * 1. 点过（持久化了 lastUsedAt）的网络，下次进页面要排在前面；
 * 2. 排序结果只由「打开时间」与「页面更新时间」决定，与列表顺序无关。
 */
class RecentNetworksTest {

    private fun topic(id: String, lastUsedAt: Long, createdAt: Long = 0L) =
        Topic(id = id, name = id, description = "", createdAt = createdAt, lastUsedAt = lastUsedAt)

    private fun page(id: String, topicId: String?, updatedAt: Long) =
        WikiPage(
            path = "$id.md",
            title = id,
            description = "",
            date = "2025-01-01",
            tags = emptyList(),
            body = "",
            updatedAt = updatedAt,
            topicId = topicId
        )

    @Test
    fun ranksByLastUsedDescending() {
        val topics = listOf(topic("a", 100), topic("b", 300), topic("c", 200))
        val result = recentNetworks(topics, emptyList())
        assertEquals(listOf("b", "c", "a"), result.map { it.id })
    }

    @Test
    fun recentlyPickedNetworkJumpsToFront() {
        val before = listOf(topic("a", 100), topic("b", 200), topic("c", 300), topic("d", 50))
        // 用户在抽屉里选了 d，仓库写入 lastUsedAt=400
        val after = before.map { if (it.id == "d") it.copy(lastUsedAt = 400) else it }
        assertEquals(listOf("c", "b", "a"), recentNetworks(before, emptyList()).map { it.id })
        assertEquals(listOf("d", "c", "b"), recentNetworks(after, emptyList()).map { it.id })
    }

    @Test
    fun pageUpdateTimeCountsAsRecency() {
        // 没打开过的网络，但从它的页面更新时间看最近被编辑过：排到前面
        val topics = listOf(topic("a", 100), topic("b", 50))
        val pages = listOf(page("p", "b", 900))
        assertEquals(listOf("b", "a"), recentNetworks(topics, pages).map { it.id })
    }

    @Test
    fun limitsToThreeItems() {
        val topics = (1..6).map { topic("t$it", it.toLong()) }
        assertEquals(3, recentNetworks(topics, emptyList(), limit = 3).size)
        assertEquals(listOf("t6", "t5", "t4"), recentNetworks(topics, emptyList()).map { it.id })
    }

    @Test
    fun tiesFallBackToCreatedAtThenName() {
        val topics = listOf(
            Topic(id = "old", name = "old", description = "", createdAt = 1, lastUsedAt = 500),
            Topic(id = "new", name = "new", description = "", createdAt = 2, lastUsedAt = 500)
        )
        assertEquals(listOf("new", "old"), recentNetworks(topics, emptyList()).map { it.id })
    }
}

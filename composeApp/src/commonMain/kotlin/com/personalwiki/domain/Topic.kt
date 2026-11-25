package com.personalwiki.domain

/**
 * 话题：给笔记与百科页面做归类。
 *
 * 「话题」是用户自己定义的顶层分类（例如「产品」「技术」「读书」），
 * 笔记与百科页面各自最多挂一个话题；没有话题的属于「未分类」。
 */
data class Topic(
    val id: String,
    val name: String,
    val createdAt: Long = 0L
)

/** 话题仓库：与笔记/百科仓库同层，三端共用接口。 */
interface TopicRepository {

    fun observeTopics(): kotlinx.coroutines.flow.Flow<List<Topic>>

    /** 按名称去重创建：已存在则直接返回已有话题。 */
    suspend fun ensure(name: String): Topic

    suspend fun rename(id: String, name: String)

    suspend fun delete(id: String)
}

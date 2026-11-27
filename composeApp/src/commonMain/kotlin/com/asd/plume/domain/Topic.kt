package com.asd.plume.domain

/**
 * 知识网络（Knowledge Network）。
 *
 * 一个知识网络是一个独立的「图谱空间」：它由若干文档组成，文档之间靠脚注引用与跨页链接相连，
 * 在 3D 视图里会被摆成立方体结构。文档的归类不靠知识网络，而靠它自己的多个标签（tags）。
 */
data class Topic(
    val id: String,
    val name: String,
    val description: String = "",
    val createdAt: Long = 0L
)

/** 知识网络仓库：与笔记/百科仓库同层，三端共用接口。 */
interface TopicRepository {

    fun observeTopics(): kotlinx.coroutines.flow.Flow<List<Topic>>

    /** 按名称去重创建：已存在则直接返回已有知识网络。 */
    suspend fun ensure(name: String, description: String = ""): Topic

    suspend fun rename(id: String, name: String)

    suspend fun delete(id: String)
}

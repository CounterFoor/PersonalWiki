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
    val createdAt: Long = 0L,
    /**
     * 最近一次被打开/使用的时间（毫秒）。
     *
     * 百科列表第一行只展示「最近使用」的 3 个网络，排序键是
     * `max(lastUsedAt, 该网络下页面最近更新时间)`；本字段负责前者，
     * 并由 [TopicRepository.markUsed] 写入后持久化（SQLDelight 的 `topic.last_used_at`）。
     */
    val lastUsedAt: Long = 0L
)

/** 知识网络仓库：与笔记/百科仓库同层，三端共用接口。 */
interface TopicRepository {

    fun observeTopics(): kotlinx.coroutines.flow.Flow<List<Topic>>

    /** 按名称去重创建：已存在则直接返回已有知识网络。 */
    suspend fun ensure(name: String, description: String = ""): Topic

    suspend fun rename(id: String, name: String)

    suspend fun delete(id: String)

    /**
     * 记录「最近使用」：百科列表用 [Topic.lastUsedAt] 决定第一行展示哪 3 个网络，
     * 所以在用户点选网络、新建网络、进入该网络的 3D 视图时调用。
     */
    suspend fun markUsed(id: String)

    /**
     * 按 id 写入/覆盖一条知识网络（云端同步把远端记录落到本地时使用）。
     *
     * 与 [ensure] 不同，这里不做名称去重创建，而是以 [topic] 为准整体覆盖：
     * id 相同则替换全部字段（name/description/createdAt/lastUsedAt）；
     * 若另一条不同 id 的记录占用了同一名称，以传入记录为准移除旧的那条，
     * 保证「名称唯一」的约束不被破坏。
     */
    suspend fun upsert(topic: Topic)
}

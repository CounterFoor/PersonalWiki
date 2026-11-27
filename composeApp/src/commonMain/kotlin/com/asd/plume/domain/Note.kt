package com.asd.plume.domain

/**
 * A single knowledge note.
 *
 * Time is stored as epoch milliseconds so the model stays platform-free.
 */
data class Note(
    val id: String,
    val title: String,
    val content: String,
    val updatedAt: Long,
    /** 文档标签：一条笔记可以挂多个标签，用于检索与分类。 */
    val tags: List<String> = emptyList()
)

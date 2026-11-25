package com.personalwiki.domain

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
    val tags: List<String> = emptyList(),
    /** 所属话题 id；null 表示未分类。 */
    val topicId: String? = null
)

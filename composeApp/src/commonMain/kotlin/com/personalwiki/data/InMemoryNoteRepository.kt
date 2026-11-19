package com.personalwiki.data

import com.personalwiki.domain.Note
import com.personalwiki.domain.NoteRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * In-memory repository used by the scaffold so the app runs before a
 * persistent storage layer exists.
 */
class InMemoryNoteRepository(
    initialNotes: List<Note> = SampleNotes
) : NoteRepository {

    private val notes = MutableStateFlow(initialNotes.sortedByDescending { it.updatedAt })

    override fun observeNotes(): Flow<List<Note>> = notes.asStateFlow()

    override suspend fun get(id: String): Note? = notes.value.firstOrNull { it.id == id }

    override suspend fun upsert(note: Note) {
        notes.update { current ->
            (current.filterNot { it.id == note.id } + note).sortedByDescending { it.updatedAt }
        }
    }

    override suspend fun delete(id: String) {
        notes.update { current -> current.filterNot { it.id == id } }
    }
}

private val sampleBaseTime = 1_760_000_000_000L

/** Demo content so the first launch is not an empty screen. */
val SampleNotes: List<Note> = listOf(
    Note(
        id = "welcome",
        title = "欢迎使用 PersonalWiki",
        content = "这是一个 Kotlin Multiplatform 脚手架：同一份 Compose UI 运行在 Android、iOS 与桌面端。\n" +
            "下一步：接入 SQLDelight 做本地持久化，再补上标签、搜索与双链。",
        updatedAt = sampleBaseTime,
        tags = listOf("入门")
    ),
    Note(
        id = "kmp-notes",
        title = "KMP 架构备忘",
        content = "共享层放 domain + data + ui；平台层只保留入口（Activity / UIViewController / Window）。",
        updatedAt = sampleBaseTime - 3_600_000,
        tags = listOf("架构")
    ),
    Note(
        id = "pkm-ideas",
        title = "知识管理功能清单",
        content = "双链、标签体系、全文搜索、每日笔记、Markdown 渲染、导出与备份。",
        updatedAt = sampleBaseTime - 86_400_000,
        tags = listOf("产品")
    )
)

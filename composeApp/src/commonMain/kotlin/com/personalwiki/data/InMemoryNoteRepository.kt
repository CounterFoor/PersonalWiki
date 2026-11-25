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
        title = "先建一个收件箱",
        content = "所有输入先进收件箱：读到的、想到的、别人发来的。\n" +
            "当天不分类也没关系，但每周要清空一次，否则收件箱会变成第二个回收站。",
        updatedAt = sampleBaseTime,
        tags = listOf("方法"),
        topicId = "topic-method"
    ),
    Note(
        id = "permanent-note",
        title = "写一条永久笔记的标准",
        content = "脱离上下文也能读懂；用自己的话写完整句子；至少连到一条已有笔记。",
        updatedAt = sampleBaseTime - 3_600_000,
        tags = listOf("笔记法", "方法"),
        topicId = "topic-method"
    ),
    Note(
        id = "weekly-review",
        title = "本周回顾的三个问题",
        content = "哪条笔记真的被用到了？哪条素材该归档？下周只推进一个项目。",
        updatedAt = sampleBaseTime - 86_400_000,
        tags = listOf("实践"),
        topicId = "topic-practice"
    )
)

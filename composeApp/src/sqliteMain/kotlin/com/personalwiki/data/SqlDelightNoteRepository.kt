package com.personalwiki.data

import app.cash.sqldelight.db.SqlDriver
import com.personalwiki.db.Note as NoteRow
import com.personalwiki.db.PersonalWikiDb
import com.personalwiki.domain.Note
import com.personalwiki.domain.NoteRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** 标签在单列里的分隔符：标签本身不含换行，比逗号更安全。 */
private const val TAG_SEPARATOR = "\n"

/**
 * 基于 SQLDelight 的 [NoteRepository] 实现，Android / iOS / Desktop 共用。
 *
 * 由各平台入口传入自己的 [SqlDriver]（Android → AndroidSqliteDriver，
 * iOS → NativeSqliteDriver，Desktop → JdbcSqliteDriver），数据库文件位置也由平台决定。
 *
 * 对外暴露的列表用 [MutableStateFlow] 缓存：每次写入后重新查一次全表，
 * 这样 UI 侧只依赖 Kotlin 的 Flow，不需要 SQLDelight 的 Flow 扩展在 Native 上的回调细节。
 */
class SqlDelightNoteRepository(driver: SqlDriver) : NoteRepository {

    private val database = PersonalWikiDb(driver)
    private val queries = database.noteQueries
    private val notes = MutableStateFlow<List<Note>>(emptyList())

    init {
        seedIfEmpty()
        notes.value = readAll()
    }

    override fun observeNotes(): Flow<List<Note>> = notes.asStateFlow()

    override suspend fun get(id: String): Note? = withContext(Dispatchers.Default) {
        queries.selectById(id).executeAsOneOrNull()?.toDomain()
    }

    override suspend fun upsert(note: Note) {
        withContext(Dispatchers.Default) {
            queries.insertOrReplace(
                id = note.id,
                title = note.title,
                content = note.content,
                updated_at = note.updatedAt,
                tags = note.tags.joinToString(TAG_SEPARATOR),
                topic_id = note.topicId
            )
            notes.value = readAll()
        }
    }

    override suspend fun delete(id: String) {
        withContext(Dispatchers.Default) {
            queries.deleteById(id)
            notes.value = readAll()
        }
    }

    private fun readAll(): List<Note> = queries.selectAll().executeAsList().map { it.toDomain() }

    /** 首次启动放入示例内容，避免打开就是空列表（与内存实现保持一致）。 */
    private fun seedIfEmpty() {
        if (queries.countAll().executeAsOne() > 0L) return
        SampleNotes.forEach { note ->
            queries.insertOrReplace(
                id = note.id,
                title = note.title,
                content = note.content,
                updated_at = note.updatedAt,
                tags = note.tags.joinToString(TAG_SEPARATOR),
                topic_id = note.topicId
            )
        }
    }
}

private fun NoteRow.toDomain(): Note = Note(
    id = id,
    title = title,
    content = content,
    updatedAt = updated_at,
    tags = tags.split(TAG_SEPARATOR).filter { it.isNotBlank() },
    topicId = topic_id
)

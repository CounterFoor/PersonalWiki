package com.personalwiki.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.personalwiki.db.PersonalWikiDb
import com.personalwiki.domain.Note
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SqlDelightNoteRepositoryTest {

    private fun newRepository(): SqlDelightNoteRepository {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        PersonalWikiDb.Schema.create(driver)
        return SqlDelightNoteRepository(driver)
    }

    @Test
    fun seedsSampleNotesOnFirstOpen() = runTest {
        val repository = newRepository()
        val notes = repository.observeNotes().first()

        assertEquals(SampleNotes.size, notes.size)
        assertEquals(SampleNotes.sortedByDescending { it.updatedAt }.map { it.id }, notes.map { it.id })
    }

    @Test
    fun upsertInsertsNewNoteAtTop() = runTest {
        val repository = newRepository()
        val note = Note(
            id = "persist-1",
            title = "持久化验证",
            content = "写入后应出现在列表首位",
            updatedAt = 1_800_000_000_000L,
            tags = listOf("测试", "持久化")
        )

        repository.upsert(note)
        val notes = repository.observeNotes().first()

        assertEquals("persist-1", notes.first().id)
        assertEquals(listOf("测试", "持久化"), assertNotNull(repository.get("persist-1")).tags)
    }

    @Test
    fun upsertUpdatesExistingNoteWithoutDuplicating() = runTest {
        val repository = newRepository()
        val original = assertNotNull(repository.get("welcome"))

        repository.upsert(original.copy(title = "改过的标题", updatedAt = original.updatedAt + 1))
        val notes = repository.observeNotes().first()

        assertEquals(SampleNotes.size, notes.size)
        assertEquals("改过的标题", assertNotNull(repository.get("welcome")).title)
    }

    @Test
    fun deleteRemovesNote() = runTest {
        val repository = newRepository()

        repository.delete("welcome")

        assertNull(repository.get("welcome"))
        assertTrue(repository.observeNotes().first().none { it.id == "welcome" })
    }
}

class SqlDelightFilePersistenceTest {

    @Test
    fun noteSurvivesRepositoryRestart() = runTest {
        val file = kotlin.io.path.createTempFile("personalwiki", ".db").toFile().also { it.delete() }
        try {
            createDesktopAppContainer(file).noteRepository.upsert(
                Note(
                    id = "restart-check",
                    title = "重启后仍在",
                    content = "用同一个库文件新建第二个仓库实例应能读到",
                    updatedAt = 1_800_000_100_000L,
                    tags = listOf("持久化")
                )
            )

            // 模拟进程重启：换成新的仓库实例，仍指向同一个库文件
            val reopened = createDesktopAppContainer(file).noteRepository.get("restart-check")

            assertEquals("重启后仍在", assertNotNull(reopened).title)
        } finally {
            file.delete()
        }
    }
}

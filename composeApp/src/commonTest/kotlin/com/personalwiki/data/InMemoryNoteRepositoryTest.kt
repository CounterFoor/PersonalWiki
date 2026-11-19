package com.personalwiki.data

import com.personalwiki.domain.Note
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InMemoryNoteRepositoryTest {

    @Test
    fun startsWithSampleNotes() = runTest {
        val repository = InMemoryNoteRepository()
        val notes = repository.observeNotes().first()
        assertTrue(notes.isNotEmpty())
        assertEquals(notes.sortedByDescending { it.updatedAt }, notes)
    }

    @Test
    fun upsertAddsNewNote() = runTest {
        val repository = InMemoryNoteRepository(initialNotes = emptyList())
        val note = Note(id = "n1", title = "标题", content = "内容", updatedAt = 1_000L)

        repository.upsert(note)

        assertEquals(listOf(note), repository.observeNotes().first())
    }

    @Test
    fun upsertReplacesExistingNote() = runTest {
        val repository = InMemoryNoteRepository(initialNotes = emptyList())
        repository.upsert(Note(id = "n1", title = "旧", content = "旧内容", updatedAt = 1_000L))
        repository.upsert(Note(id = "n1", title = "新", content = "新内容", updatedAt = 2_000L))

        val notes = repository.observeNotes().first()
        assertEquals(1, notes.size)
        assertEquals("新", notes.single().title)
    }

    @Test
    fun deleteRemovesNote() = runTest {
        val repository = InMemoryNoteRepository(initialNotes = emptyList())
        repository.upsert(Note(id = "n1", title = "标题", content = "内容", updatedAt = 1_000L))

        repository.delete("n1")

        assertTrue(repository.observeNotes().first().isEmpty())
        assertNull(repository.get("n1"))
    }
}

package com.personalwiki.domain

import kotlinx.coroutines.flow.Flow

/**
 * Storage abstraction for notes.
 *
 * The scaffold ships an in-memory implementation; a persistent
 * implementation (SQLDelight) will replace it behind this interface.
 */
interface NoteRepository {

    fun observeNotes(): Flow<List<Note>>

    suspend fun get(id: String): Note?

    suspend fun upsert(note: Note)

    suspend fun delete(id: String)
}

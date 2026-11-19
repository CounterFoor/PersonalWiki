package com.personalwiki

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.personalwiki.data.InMemoryNoteRepository
import com.personalwiki.domain.NoteRepository
import com.personalwiki.ui.notes.NotesScreen
import com.personalwiki.ui.theme.PersonalWikiTheme

/**
 * Shared root of the app.
 *
 * [repository] is injectable so tests and future DI can supply a
 * persistent implementation instead of the in-memory one.
 */
@Composable
fun App(repository: NoteRepository? = null) {
    val noteRepository = repository ?: remember { InMemoryNoteRepository() }
    PersonalWikiTheme {
        NotesScreen(noteRepository)
    }
}

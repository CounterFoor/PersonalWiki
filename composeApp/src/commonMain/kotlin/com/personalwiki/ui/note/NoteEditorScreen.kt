package com.personalwiki.ui.note

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.personalwiki.domain.Note
import com.personalwiki.domain.NoteRepository
import com.personalwiki.platform.nowMillis
import kotlinx.coroutines.launch

/**
 * 笔记编辑页。[noteId] 为 null 时是新建。
 *
 * 保存/删除后通过 [onDone] 返回上一页，由 Navigator 负责出栈。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorScreen(
    repository: NoteRepository,
    noteId: String?,
    onDone: () -> Unit
) {
    val scope = rememberCoroutineScope()

    var title by remember(noteId) { mutableStateOf("") }
    var content by remember(noteId) { mutableStateOf("") }
    var tags by remember(noteId) { mutableStateOf(emptyList<String>()) }
    var loaded by remember(noteId) { mutableStateOf(noteId == null) }

    LaunchedEffect(noteId) {
        if (noteId != null) {
            repository.get(noteId)?.let { note ->
                title = note.title
                content = note.content
                tags = note.tags
            }
            loaded = true
        }
    }

    fun save() {
        val timestamp = nowMillis()
        scope.launch {
            repository.upsert(
                Note(
                    id = noteId ?: "note-$timestamp",
                    title = title.trim(),
                    content = content.trim(),
                    updatedAt = timestamp,
                    tags = tags
                )
            )
            onDone()
        }
    }

    fun delete() {
        if (noteId == null) return
        scope.launch {
            repository.delete(noteId)
            onDone()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (noteId == null) "新建笔记" else "编辑笔记") },
                navigationIcon = {
                    TextButton(onClick = onDone) { Text("返回") }
                },
                actions = {
                    if (noteId != null) {
                        TextButton(onClick = ::delete) { Text("删除") }
                    }
                    TextButton(onClick = ::save, enabled = loaded && title.isNotBlank()) {
                        Text("保存")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("标题") },
                singleLine = true
            )
            OutlinedTextField(
                value = content,
                onValueChange = { content = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                label = { Text("内容（Markdown 渲染待接入）") },
                textStyle = MaterialTheme.typography.bodyLarge
            )
        }
    }
}

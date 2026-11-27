package com.asd.plume.ui.note

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.asd.plume.domain.Note
import com.asd.plume.domain.NoteRepository
import com.asd.plume.domain.TopicRepository
import com.asd.plume.platform.nowMillis
import com.asd.plume.ui.components.AppIcon
import com.asd.plume.ui.components.AppIconKind
import com.asd.plume.ui.components.ChipRow
import com.asd.plume.ui.components.IconAction
import com.asd.plume.ui.components.TopicChip
import com.asd.plume.ui.theme.Spacing
import kotlinx.coroutines.launch

/**
 * 笔记编辑页。[noteId] 为 null 时是新建。
 *
 * 交互上刻意「去表单化」：标题是 24sp 无边框输入，正文占满剩余空间，
 * 保存按钮常驻右上角并只在标题非空且加载完成时可用。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorScreen(
    repository: NoteRepository,
    noteId: String?,
    onDone: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme

    var title by remember(noteId) { mutableStateOf("") }
    var content by remember(noteId) { mutableStateOf("") }
    var tagsText by remember(noteId) { mutableStateOf("") }
    var loaded by remember(noteId) { mutableStateOf(noteId == null) }

    LaunchedEffect(noteId) {
        if (noteId != null) {
            repository.get(noteId)?.let { note ->
                title = note.title
                content = note.content
                tagsText = note.tags.joinToString(", ")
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
                    tags = parseTags(tagsText)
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

    val canSave = loaded && title.isNotBlank()

    Scaffold(
        containerColor = scheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = scheme.background),
                title = {
                    Text(
                        text = if (noteId == null) "新建笔记" else "编辑笔记",
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSurfaceVariant
                    )
                },
                navigationIcon = {
                    IconAction(kind = AppIconKind.Back, onClick = onDone)
                },
                actions = {
                    if (noteId != null) {
                        IconAction(
                            kind = AppIconKind.Trash,
                            onClick = ::delete
                        )
                        Spacer(modifier = Modifier.padding(horizontal = 2.dp))
                    }
                    SaveButton(enabled = canSave, onClick = ::save)
                    Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                }
            )
        },
        bottomBar = {
            EditorFooter(
                charCount = content.length,
                updatedLabel = if (noteId == null) "尚未保存" else "已载入本地数据库"
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = Spacing.xl, vertical = Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                BasicTextField(
                    value = title,
                    onValueChange = { title = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.headlineMedium.copy(
                        color = scheme.onSurface,
                        fontWeight = FontWeight.Bold
                    ),
                    cursorBrush = SolidColor(scheme.primary)
                )
                if (title.isBlank()) {
                    Text(
                        text = "标题",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.Bold
                        ),
                        color = scheme.onSurfaceVariant.copy(alpha = 0.45f)
                    )
                }
            }


            // 标签：一条文档可以有多个标签，用逗号分隔输入
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                AppIcon(
                    kind = AppIconKind.Tag,
                    size = 14.dp,
                    tint = scheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
                Box(modifier = Modifier.weight(1f)) {
                    BasicTextField(
                        value = tagsText,
                        onValueChange = { tagsText = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurfaceVariant),
                        cursorBrush = SolidColor(scheme.primary),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (tagsText.isBlank()) {
                        Text(
                            text = "标签，用逗号分隔（例如 方法, 笔记法）",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant.copy(alpha = 0.45f)
                        )
                    }
                }
            }

            AppIcon(
                kind = AppIconKind.Sparkle,
                size = 14.dp,
                tint = scheme.primary.copy(alpha = 0.8f)
            )

            Box(modifier = Modifier
                .fillMaxWidth()
                .weight(1f)) {
                BasicTextField(
                    value = content,
                    onValueChange = { content = it },
                    modifier = Modifier.fillMaxSize(),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
                    cursorBrush = SolidColor(scheme.primary)
                )
                if (content.isBlank()) {
                    Text(
                        text = "从这里开始写…\n支持 Markdown，之后可在百科里引用这条笔记。",
                        style = MaterialTheme.typography.bodyLarge,
                        color = scheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                }
            }
        }
    }
}

@Composable
private fun SaveButton(enabled: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = if (enabled) scheme.primary else scheme.surfaceContainerHigh,
        contentColor = if (enabled) scheme.onPrimary else scheme.onSurfaceVariant
    ) {
        Text(
            text = "保存",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp)
        )
    }
}

@Composable
private fun EditorFooter(charCount: Int, updatedLabel: String) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = scheme.surfaceContainerLow,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(
            topStart = 18.dp,
            topEnd = 18.dp
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.xl, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIcon(
                kind = AppIconKind.Clock,
                size = 13.dp,
                tint = scheme.onSurfaceVariant
            )
            Text(
                text = "  $updatedLabel",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "$charCount 字",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant
            )
        }
    }
}

/** 把「方法, 笔记法」这样的输入解析成标签列表。 */
private fun parseTags(raw: String): List<String> =
    raw.split(',', '，')
        .map { it.trim().removePrefix("#") }
        .filter { it.isNotEmpty() }
        .distinct()

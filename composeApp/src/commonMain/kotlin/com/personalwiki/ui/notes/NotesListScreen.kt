package com.personalwiki.ui.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.personalwiki.domain.Note
import com.personalwiki.domain.NoteRepository
import com.personalwiki.domain.TopicRepository
import com.personalwiki.navigation.Screen
import com.personalwiki.platform.nowMillis
import com.personalwiki.ui.components.AppBottomBar
import com.personalwiki.ui.components.AppIcon
import com.personalwiki.ui.components.ChipRow
import com.personalwiki.ui.components.AppIconKind
import com.personalwiki.ui.components.EmptyState
import com.personalwiki.ui.components.HeroHeader
import com.personalwiki.ui.components.PillSearchField
import com.personalwiki.ui.components.RoundIconAction
import com.personalwiki.ui.components.SectionHeader
import com.personalwiki.ui.components.TopicChip
import com.personalwiki.ui.components.TagPill
import com.personalwiki.ui.theme.Radius
import com.personalwiki.ui.theme.Spacing
import com.personalwiki.util.relativeTimeLabel
import kotlinx.coroutines.launch

/**
 * 笔记首页：渐变头图 + 统计 + 胶囊搜索 + 卡片列表。
 *
 * 顶部不再用 TopAppBar：移动端首屏信息密度低，头图能同时承担标题、副标题与统计。
 */
@Composable
fun NotesListScreen(
    repository: NoteRepository,
    topicRepository: TopicRepository,
    onCreateNote: () -> Unit,
    onOpenNote: (String) -> Unit,
    onSelectTab: (Screen) -> Unit
) {
    val notes by repository.observeNotes().collectAsState(initial = emptyList())
    val topics by topicRepository.observeTopics().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var selectedTopicId by rememberSaveable { mutableStateOf<String?>(null) }

    val visibleNotes = remember(notes, query, selectedTopicId) {
        notes.filter { note ->
            val topicOk = selectedTopicId == null || note.topicId == selectedTopicId
            val queryOk = query.isBlank() ||
                note.title.contains(query, ignoreCase = true) ||
                note.content.contains(query, ignoreCase = true) ||
                note.tags.any { it.contains(query, ignoreCase = true) }
            topicOk && queryOk
        }
    }
    val now = remember(notes) { nowMillis() }
    val tagCount = remember(notes) { notes.flatMap { it.tags }.toSet().size }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = { AppBottomBar(selected = Screen.Notes, onSelect = onSelectTab) },
        floatingActionButton = { CreateNoteFab(onClick = onCreateNote) }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = Spacing.screenHorizontal,
                end = Spacing.screenHorizontal,
                top = Spacing.md,
                bottom = Spacing.listBottom
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            item(key = "hero") {
                HeroHeader(
                    title = "PersonalWiki",
                    subtitle = "笔记与百科放在一处：记录、引用、再连成网。",
                    stats = listOf(
                        notes.size.toString() to "条笔记",
                        tagCount.toString() to "个标签",
                        visibleNotes.count { it.tags.isNotEmpty() }.toString() to "有标签"
                    )
                )
            }
            item(key = "search") {
                PillSearchField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "搜索标题、正文或标签"
                )
            }
            item(key = "topics") {
                ChipRow {
                    item {
                        TopicChip(
                            text = "全部",
                            selected = selectedTopicId == null,
                            onClick = { selectedTopicId = null }
                        )
                    }
                    topics.forEach { topic ->
                        item(key = topic.id) {
                            TopicChip(
                                text = topic.name,
                                selected = selectedTopicId == topic.id,
                                onClick = {
                                    selectedTopicId = if (selectedTopicId == topic.id) null else topic.id
                                }
                            )
                        }
                    }
                }
            }
            item(key = "section") {
                SectionHeader(
                    title = if (query.isBlank()) "最近更新" else "搜索结果",
                    count = visibleNotes.size
                )
            }

            if (visibleNotes.isEmpty()) {
                item(key = "empty") {
                    if (notes.isEmpty()) {
                        EmptyState(
                            icon = AppIconKind.Notes,
                            title = "还没有笔记",
                            message = "点右下角的加号，写下第一条想法"
                        )
                    } else {
                        EmptyState(
                            icon = AppIconKind.Search,
                            title = "没有匹配的笔记",
                            message = "换个关键词试试，或清空搜索"
                        )
                    }
                }
            } else {
                items(visibleNotes, key = { it.id }) { note ->
                    NoteCard(
                        note = note,
                        topicName = topics.firstOrNull { it.id == note.topicId }?.name,
                        now = now,
                        onOpen = { onOpenNote(note.id) },
                        onDelete = { scope.launch { repository.delete(note.id) } }
                    )
                }
            }
        }
    }
}

@Composable
private fun CreateNoteFab(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        shadowElevation = 8.dp,
        modifier = Modifier
            .width(62.dp)
            .height(62.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            AppIcon(
                kind = AppIconKind.Plus,
                size = 26.dp,
                tint = MaterialTheme.colorScheme.onPrimary
            )
        }
    }
}

@Composable
private fun NoteCard(
    note: Note,
    topicName: String?,
    now: Long,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.card))
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(Radius.card),
        color = scheme.surface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(modifier = Modifier.height(intrinsicSize = androidx.compose.foundation.layout.IntrinsicSize.Min)) {
            // 左侧色条：卡片的一点点「书签感」
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(scheme.primary.copy(alpha = 0.7f))
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = note.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    RoundIconAction(
                        kind = AppIconKind.Trash,
                        contentDescription = "删除笔记",
                        onClick = onDelete,
                        tint = scheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }
                if (note.content.isNotBlank()) {
                    Text(
                        text = note.content,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
                ) {
                    if (topicName != null) {
                        TagPill(
                            text = topicName,
                            container = scheme.secondaryContainer,
                            content = scheme.onSecondaryContainer
                        )
                    }
                    note.tags.take(3 - if (topicName != null) 1 else 0).forEach { tag -> TagPill(text = "#$tag") }
                    Spacer(modifier = Modifier.weight(1f))
                    AppIcon(
                        kind = AppIconKind.Clock,
                        size = 13.dp,
                        tint = scheme.onSurfaceVariant.copy(alpha = 0.75f)
                    )
                    Text(
                        text = relativeTimeLabel(now, note.updatedAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

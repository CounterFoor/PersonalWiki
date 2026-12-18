package com.asd.plume.ui.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asd.plume.domain.Note
import com.asd.plume.domain.NoteRepository
import com.asd.plume.image.ImageImportResult
import com.asd.plume.image.ImagePickResult
import com.asd.plume.image.MarkdownImageService
import com.asd.plume.image.rememberImagePicker
import com.asd.plume.image.rememberImageStore
import com.asd.plume.markdown.MarkdownEditing
import com.asd.plume.markdown.MarkdownFormat
import com.asd.plume.navigation.AppCommand
import com.asd.plume.navigation.AppCommands
import com.asd.plume.platform.nowMillis
import com.asd.plume.ui.components.AppIcon
import com.asd.plume.ui.components.AppIconKind
import com.asd.plume.ui.components.TagPill
import com.asd.plume.ui.note.MarkdownLiveField
import com.asd.plume.ui.note.PreviewBody
import com.asd.plume.i18n.I18n
import com.asd.plume.ui.note.codePointLength
import com.asd.plume.ui.theme.DesktopMetrics
import com.asd.plume.ui.theme.Radius
import com.asd.plume.ui.theme.Spacing
import kotlinx.coroutines.launch

/**
 * 桌面编辑区（三栏布局的右栏）。
 *
 * 与手机版 [com.asd.plume.ui.note.NoteEditorScreen] 的区别不是「换个外观」，而是
 * 换了一套桌面语义：没有页面级返回（选择由左/中栏完成）、保存后停留在编辑器、
 * 编辑/预览是同一块画布上的两种视图、快捷键 Ctrl+S 与菜单「保存」共用同一个函数。
 */
@Composable
internal fun DesktopNoteEditorPane(
    repository: NoteRepository,
    noteId: String?,
    draftTitle: String? = null,
    draftBody: String? = null,
    draftSource: String? = null,
    onSaved: (String) -> Unit,
    onDeleted: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val imageStore = rememberImageStore()
    val imageService = remember(imageStore) { MarkdownImageService(imageStore) }

    var workingId by remember(noteId) { mutableStateOf(noteId) }
    var savedAt by remember(noteId) { mutableStateOf<Long?>(null) }
    var draftConsumed by remember(noteId) { mutableStateOf(false) }
    var title by remember(noteId) { mutableStateOf("") }
    var content by remember(noteId) { mutableStateOf(TextFieldValue("")) }
    var tagsText by remember(noteId) { mutableStateOf("") }
    var loaded by remember(noteId) { mutableStateOf(noteId == null && draftTitle == null) }
    var mode by remember(noteId) { mutableStateOf(DesktopEditorMode.Edit) }
    var importing by remember(noteId) { mutableStateOf(false) }
    var status by remember(noteId) { mutableStateOf<String?>(null) }
    var pendingDelete by remember(noteId) { mutableStateOf(false) }

    LaunchedEffect(noteId) {
        if (noteId != null) {
            repository.get(noteId)?.let { note ->
                title = note.title
                content = TextFieldValue(note.content)
                tagsText = note.tags.joinToString(", ")
                // 打开已有笔记时底部状态栏应显示「已保存 · 更新于 …」，而不是「尚未保存」。
                savedAt = note.updatedAt
            }
            loaded = true
        }
    }

    LaunchedEffect(noteId, draftTitle, draftBody) {
        if (noteId == null && !draftConsumed && draftTitle != null) {
            title = draftTitle
            content = TextFieldValue(draftBody.orEmpty())
            loaded = true
            draftConsumed = true
        }
    }

    val picker = rememberImagePicker { result ->
        when (result) {
            is ImagePickResult.Picked -> {
                importing = true
                scope.launch {
                    when (val imported = imageService.import(result.fileName, result.bytes)) {
                        is ImageImportResult.Imported -> {
                            val edit = MarkdownEditing.insertBlock(
                                text = content.text,
                                selectionStart = content.selection.start,
                                selectionEnd = content.selection.end,
                                snippet = imported.markdown
                            )
                            content = TextFieldValue(edit.text, TextRange(edit.cursor))
                            mode = DesktopEditorMode.Edit
                            status = I18n.t("已插入图片", "Image inserted")
                        }

                        ImageImportResult.Unsupported -> status = I18n.t("当前平台暂不支持插入图片", "Image insertion is not supported on this platform")
                        is ImageImportResult.Failed -> status = I18n.t("图片导入失败：${imported.message}", "Image import failed: ${imported.message}")
                    }
                    importing = false
                }
            }

            is ImagePickResult.Unsupported -> status = result.message
            is ImagePickResult.Failed -> status = I18n.t("选择图片失败：${result.message}", "Image picker failed: ${result.message}")
            ImagePickResult.Cancelled -> Unit
        }
    }

    fun save() {
        if (title.isBlank() || !loaded) return
        val timestamp = nowMillis()
        val body = content.text
        val tags = parseDesktopTags(tagsText)
        scope.launch {
            val id = workingId ?: "note-$timestamp"
            repository.upsert(
                Note(
                    id = id,
                    title = title.trim(),
                    content = body.trim(),
                    updatedAt = timestamp,
                    tags = tags
                )
            )
            workingId = id
            savedAt = timestamp
            status = I18n.t("已保存", "Saved")
            onSaved(id)
        }
    }

    val canSave = loaded && title.isNotBlank()
    val latestCanSave by rememberUpdatedState(canSave)
    LaunchedEffect(Unit) {
        AppCommands.commands.collect { command ->
            when (command) {
                AppCommand.Save -> if (latestCanSave) save()
                else -> Unit
            }
        }
    }

    Column(modifier = modifier.fillMaxSize().background(scheme.surface)) {
        DesktopEditorToolbar(
            mode = mode,
            onModeChange = { mode = it },
            canSave = canSave,
            canDelete = workingId != null,
            status = status,
            onSave = ::save,
            onDelete = { pendingDelete = true }
        )
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.35f))
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (mode) {
                DesktopEditorMode.Edit -> DesktopEditorBody(
                    title = title,
                    onTitleChange = { title = it },
                    tagsText = tagsText,
                    onTagsTextChange = { tagsText = it },
                    content = content,
                    onContentChange = { content = it },
                    importing = importing,
                    imageSupported = imageStore.isSupported,
                    onInsertImage = { picker.launch() },
                    onFormat = { format ->
                        val edit = format.apply(content.text, content.selection.start, content.selection.end)
                        content = TextFieldValue(edit.text, TextRange(edit.selStart, edit.selEnd))
                    }
                )

                DesktopEditorMode.Preview -> PreviewBody(
                    innerPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                    title = title,
                    tags = parseDesktopTags(tagsText),
                    body = content.text,
                    imageStore = imageStore
                )
            }
        }
        DesktopEditorStatusBar(
            charCount = codePointLength(content.text),
            savedAt = savedAt,
            sourceLabel = draftSource
        )
    }

    if (pendingDelete) {
        DesktopConfirmDialog(
            title = I18n.t("删除这条笔记？", "Delete this note?"),
            message = I18n.t("删除后无法恢复。图片文件会留在数据目录里，不会一并删除。", "This cannot be undone. Image files stay in the data folder."),
            confirmLabel = I18n.t("删除", "Delete"),
            onConfirm = {
                pendingDelete = false
                val id = workingId ?: return@DesktopConfirmDialog
                scope.launch {
                    repository.delete(id)
                    onDeleted()
                }
            },
            onDismiss = { pendingDelete = false }
        )
    }
}

@Composable
private fun DesktopEditorToolbar(
    mode: DesktopEditorMode,
    onModeChange: (DesktopEditorMode) -> Unit,
    canSave: Boolean,
    canDelete: Boolean,
    status: String?,
    onSave: () -> Unit,
    onDelete: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().height(DesktopMetrics.headerHeight).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        DesktopSegmented(
            options = DesktopEditorMode.entries.map { it.label },
            selectedIndex = mode.ordinal,
            onSelect = { onModeChange(DesktopEditorMode.entries[it]) }
        )
        if (status != null) {
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = status,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = scheme.onSurfaceVariant.copy(alpha = 0.8f)
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        if (canDelete) {
            DesktopIconButton(kind = AppIconKind.Trash, onClick = onDelete)
            Spacer(modifier = Modifier.width(4.dp))
        }
        DesktopPrimaryButton(text = I18n.t("保存", "Save"), onClick = onSave, enabled = canSave)
    }
}

@Composable
private fun DesktopEditorBody(
    title: String,
    onTitleChange: (String) -> Unit,
    tagsText: String,
    onTagsTextChange: (String) -> Unit,
    content: TextFieldValue,
    onContentChange: (TextFieldValue) -> Unit,
    importing: Boolean,
    imageSupported: Boolean,
    onInsertImage: () -> Unit,
    onFormat: (MarkdownFormat) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        ReadingColumn(modifier = Modifier.padding(top = 28.dp, bottom = Spacing.xl)) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(Spacing.md)
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    BasicTextField(
                        value = title,
                        onValueChange = onTitleChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.headlineLarge.copy(
                            color = scheme.onSurface,
                            fontWeight = FontWeight.Bold,
                            fontSize = 30.sp,
                            lineHeight = 39.sp,
                            letterSpacing = (-0.4).sp
                        ),
                        cursorBrush = SolidColor(scheme.primary)
                    )
                    if (title.isBlank()) {
                        Text(
                            text = I18n.t("标题", "Title"),
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 30.sp,
                                lineHeight = 39.sp,
                                letterSpacing = (-0.4).sp
                            ),
                            color = scheme.onSurfaceVariant.copy(alpha = 0.35f)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    AppIcon(kind = AppIconKind.Tag, size = 14.dp, tint = scheme.onSurfaceVariant)
                    Box(modifier = Modifier.weight(1f)) {
                        BasicTextField(
                            value = tagsText,
                            onValueChange = onTagsTextChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurfaceVariant),
                            cursorBrush = SolidColor(scheme.primary),
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (tagsText.isBlank()) {
                            Text(
                                text = I18n.t("标签，用逗号分隔（例如 方法, 笔记法）", "Tags, comma separated (e.g. method, zettel)"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant.copy(alpha = 0.45f)
                            )
                        }
                    }
                    val tags = parseDesktopTags(tagsText)
                    if (tags.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            tags.take(3).forEach { TagPill(text = "#$it") }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    Surface(
                        onClick = onInsertImage,
                        enabled = !importing,
                        shape = RoundedCornerShape(percent = 50),
                        color = scheme.surfaceContainerHigh,
                        contentColor = scheme.onSurfaceVariant
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            AppIcon(kind = AppIconKind.Plus, size = 12.dp, tint = scheme.onSurfaceVariant)
                            Text(
                                text = if (importing) I18n.t("正在插入…", "Inserting…") else I18n.t("插入图片", "Insert image"),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                            )
                        }
                    }
                    Text(
                        text = if (imageSupported) I18n.t("Markdown · 图片复制进数据目录", "Markdown · images are copied into the data folder") else I18n.t("当前平台暂不支持插入图片", "Image insertion is not supported on this platform"),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = scheme.onSurfaceVariant.copy(alpha = 0.64f)
                    )
                }

                // 所见即所得 + 桌面快捷键（Ctrl+B / I / E / K、Alt+1~3）。
                // 段落之间留出比手机更大的间距，长文读起来才像「文档」而不是「表单」。
                MarkdownLiveField(
                    value = content,
                    onValueChange = onContentChange,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 420.dp),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 16.sp,
                        lineHeight = 30.sp,
                        letterSpacing = 0.15.sp
                    ),
                    onFormat = onFormat
                )
            }
        }
    }
}

@Composable
private fun DesktopEditorStatusBar(charCount: Int, savedAt: Long?, sourceLabel: String?) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.7f))
        Row(
            modifier = Modifier.fillMaxWidth().height(30.dp).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 一枚小圆点代替时钟图标：已保存是靛蓝，未保存是中性灰。
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (savedAt != null) scheme.primary.copy(alpha = 0.85f)
                        else scheme.outline.copy(alpha = 0.55f)
                    )
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = when {
                    savedAt != null -> I18n.t("已保存", "Saved")
                    sourceLabel != null -> I18n.t("来自 $sourceLabel", "From $sourceLabel")
                    else -> I18n.t("尚未保存", "Not saved yet")
                },
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = scheme.onSurfaceVariant.copy(alpha = 0.78f)
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = I18n.t("$charCount 字 · Ctrl+S 保存", "$charCount chars · Ctrl+S to save"),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = scheme.onSurfaceVariant.copy(alpha = 0.62f)
            )
        }
    }
}

internal enum class DesktopEditorMode(val label: String) {
    Edit(I18n.t("编辑", "Edit")),
    Preview(I18n.t("预览", "Preview"))
}

/** 桌面端标签解析：与移动端同一规则（中英文逗号、去 #、去重）。 */
internal fun parseDesktopTags(raw: String): List<String> =
    raw.split(',', '，')
        .map { it.trim().removePrefix("#") }
        .filter { it.isNotEmpty() }
        .distinct()

/** 圆角分段控件（桌面用：8dp 圆角浅槽 + 白色滑块，和按钮、搜索框同一套圆角语言）。 */
@Composable
internal fun DesktopSegmented(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(Radius.xs))
            .background(scheme.surfaceContainerHigh)
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            SegmentedItem(label = label, selected = selected, onClick = { onSelect(index) })
        }
    }
}

@Composable
private fun SegmentedItem(label: String, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(
                when {
                    selected -> scheme.surface
                    hovered -> scheme.onSurface.copy(alpha = 0.05f)
                    else -> Color.Transparent
                }
            )
            .then(
                if (selected) {
                    Modifier.border(1.dp, scheme.outlineVariant.copy(alpha = 0.85f), shape)
                } else {
                    Modifier
                }
            )
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 4.5.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = if (selected) scheme.onSurface else scheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun DesktopConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), color = scheme.surface, tonalElevation = 6.dp) {
            Column(
                modifier = Modifier.width(380.dp).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, lineHeight = 20.sp),
                    color = scheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                ) {
                    Surface(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(percent = 50),
                        color = scheme.surfaceContainerHigh,
                        contentColor = scheme.onSurfaceVariant
                    ) {
                        Text(
                            text = I18n.t("取消", "Cancel"),
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                    Surface(
                        onClick = onConfirm,
                        shape = RoundedCornerShape(percent = 50),
                        color = scheme.error,
                        contentColor = scheme.onError
                    ) {
                        Text(
                            text = confirmLabel,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }
    }
}

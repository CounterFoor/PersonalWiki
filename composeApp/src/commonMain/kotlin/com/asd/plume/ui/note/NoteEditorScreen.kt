package com.asd.plume.ui.note

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.asd.plume.domain.Note
import com.asd.plume.domain.NoteRepository
import com.asd.plume.image.ImageImportResult
import com.asd.plume.image.ImagePickResult
import com.asd.plume.image.ImageStore
import com.asd.plume.image.MarkdownImageService
import com.asd.plume.image.rememberImagePicker
import com.asd.plume.image.rememberImageStore
import com.asd.plume.markdown.MarkdownEditing
import com.asd.plume.markdown.MarkdownFormat
import com.asd.plume.navigation.AppCommand
import com.asd.plume.navigation.AppCommands
import com.asd.plume.platform.isDesktopPlatform
import com.asd.plume.platform.nowMillis
import com.asd.plume.ui.components.AppIcon
import com.asd.plume.ui.components.AppIconKind
import com.asd.plume.ui.components.IconAction
import com.asd.plume.i18n.I18n
import com.asd.plume.ui.theme.IconSize
import com.asd.plume.ui.theme.LocalReducedMotion
import com.asd.plume.ui.theme.Motion
import com.asd.plume.ui.theme.Spacing
import com.asd.plume.ui.wiki.MarkdownBody
import kotlinx.coroutines.launch

/**
 * 笔记编辑页。[noteId] 为 null 时是新建。
 *
 * 交互上刻意「去表单化」：标题是 24sp 无边框输入，正文占满剩余空间，
 * 保存按钮常驻右上角并只在标题非空且加载完成时可用。
 *
 * 端侧 Markdown：右上角「编辑 / 预览」切换，预览直接渲染富文本；
 * 「插入图片」把系统选择器给出的图片复制进应用数据目录，正文只写
 * `![alt](image://<id>)` 引用（图片本体不进正文/数据库）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorScreen(
    repository: NoteRepository,
    noteId: String?,
    onDone: () -> Unit,
    /**
     * 打开 `.md` 时的预填草稿（design D19）。只有 `noteId == null` 时生效，
     * 每个页面实例消费一次；真正的文件解析在打开通道里做，这里只接文本。
     */
    draftTitle: String? = null,
    draftBody: String? = null,
    /** 草稿来源文件名，显示在底部状态栏（D28）。 */
    draftSource: String? = null
) {
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val reducedMotion = LocalReducedMotion.current
    val snackbarHostState = remember { SnackbarHostState() }
    val imageStore = rememberImageStore()
    val imageService = remember(imageStore) { MarkdownImageService(imageStore) }

    // 页面内的「当前笔记 id」：新建后保存会拿到 id，第二次保存必须更新同一条而不是再插一条。
    var workingId by remember(noteId) { mutableStateOf(noteId) }
    var savedAt by remember(noteId) { mutableStateOf<Long?>(null) }
    var draftConsumed by remember(noteId) { mutableStateOf(false) }
    var title by remember(noteId) { mutableStateOf("") }
    var content by remember(noteId) { mutableStateOf(TextFieldValue("")) }
    var tagsText by remember(noteId) { mutableStateOf("") }
    var loaded by remember(noteId) { mutableStateOf(noteId == null && draftTitle == null) }
    var mode by remember(noteId) { mutableStateOf(EditorMode.Edit) }
    var importing by remember(noteId) { mutableStateOf(false) }

    fun notify(message: String) {
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    LaunchedEffect(noteId) {
        if (noteId != null) {
            repository.get(noteId)?.let { note ->
                title = note.title
                content = TextFieldValue(note.content)
                tagsText = note.tags.joinToString(", ")
            }
            loaded = true
        }
    }

    // 草稿只消费一次：旋转/重组不会把用户已经改动过的内容覆盖回去。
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
                            mode = EditorMode.Edit
                            notify(I18n.t("已插入图片", "Image inserted"))
                        }

                        ImageImportResult.Unsupported -> notify(I18n.t("当前平台暂不支持插入图片", "Image insertion is not supported on this platform"))
                        is ImageImportResult.Failed -> notify(I18n.t("图片导入失败：${imported.message}", "Image import failed: ${imported.message}"))
                    }
                    importing = false
                }
            }

            is ImagePickResult.Unsupported -> notify(result.message)
            is ImagePickResult.Failed -> notify(I18n.t("选择图片失败：${result.message}", "Image picker failed: ${result.message}"))
            ImagePickResult.Cancelled -> Unit
        }
    }

    fun save() {
        val timestamp = nowMillis()
        val currentContent = content.text
        scope.launch {
            val id = workingId ?: "note-$timestamp"
            repository.upsert(
                Note(
                    id = id,
                    title = title.trim(),
                    content = currentContent.trim(),
                    updatedAt = timestamp,
                    tags = parseTags(tagsText)
                )
            )
            workingId = id
            savedAt = timestamp
            if (isDesktopPlatform) {
                // D10（仅桌面）：保存后停留在编辑器，用户通常还要接着写；移动端仍返回列表。
                notify(I18n.t("已保存", "Saved"))
            } else {
                onDone()
            }
        }
    }

    fun delete() {
        val id = workingId ?: return
        // 图片不随笔记删除：同一个 id 可能被多处引用，孤儿图片留给后续清理任务。
        scope.launch {
            repository.delete(id)
            onDone()
        }
    }

    val canSave = loaded && title.isNotBlank()

    // 桌面端 Ctrl+S：标题非空才保存（与右上角「保存」同一个函数，避免两条路径行为分叉）
    val latestCanSave by rememberUpdatedState(canSave)
    LaunchedEffect(Unit) {
        AppCommands.commands.collect { command ->
            if (command == AppCommand.Save && latestCanSave) save()
        }
    }

    Scaffold(
        containerColor = scheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = scheme.background),
                title = {
                    Text(
                        text = if (workingId == null) I18n.t("新建笔记", "New note") else I18n.t("编辑笔记", "Edit note"),
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSurfaceVariant
                    )
                },
                navigationIcon = {
                    IconAction(kind = AppIconKind.Back, onClick = onDone)
                },
                actions = {
                    if (workingId != null) {
                        IconAction(
                            kind = AppIconKind.Trash,
                            onClick = ::delete
                        )
                    }
                    SaveButton(enabled = canSave, onClick = ::save)
                    Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                }
            )
        },
        bottomBar = {
            EditorFooter(
                charCount = codePointLength(content.text),
                updatedLabel = when {
                    savedAt != null -> I18n.t("已保存", "Saved")
                    workingId != null -> I18n.t("已载入本地数据库", "Loaded from local database")
                    else -> I18n.t("尚未保存", "Not saved yet")
                },
                sourceLabel = draftSource
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                // Scaffold 的内容从 y=0 开始铺，必须自己吃掉 app bar 的高度，
                // 否则模式条会被顶栏盖住（视觉上像「没有切换按钮」）。
                .padding(innerPadding)
        ) {
            // 模式条独立成行：窄屏（鸿蒙手机）上「预览」也不会被顶栏的删除/保存挤没。
            EditorModeBar(mode = mode, onChange = { mode = it })
            // 编辑 ⇄ 预览是一次「换镜」：淡入并极轻微放大，而不是内容瞬切。
            // 两个模式的滚动位置各自保留（PreviewBody 有自己的 ScrollState），不会互相干扰。
            AnimatedContent(
                targetState = mode,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = {
                    if (reducedMotion) {
                        return@AnimatedContent EnterTransition.None togetherWith ExitTransition.None
                    }
                    (fadeIn(tween(Motion.Standard, delayMillis = 60, easing = Motion.Decelerate)) +
                        scaleIn(tween(Motion.Standard, easing = Motion.Decelerate), initialScale = 0.985f))
                        .togetherWith(fadeOut(tween(Motion.Fast, easing = Motion.Accelerate)))
                },
                label = "editorMode"
            ) { current ->
                when (current) {
                    EditorMode.Edit -> EditorBody(
                        innerPadding = PaddingValues(0.dp),
                        title = title,
                        onTitleChange = { title = it },
                        tagsText = tagsText,
                        onTagsTextChange = { tagsText = it },
                        content = content,
                        onContentChange = { content = it },
                        importing = importing,
                        imageSupported = imageStore.isSupported,
                        onInsertImage = { picker.launch() }
                    )

                    EditorMode.Preview -> PreviewBody(
                        innerPadding = PaddingValues(0.dp),
                        title = title,
                        tags = parseTags(tagsText),
                        body = content.text,
                        imageStore = imageStore
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorBody(
    innerPadding: PaddingValues,
    title: String,
    onTitleChange: (String) -> Unit,
    tagsText: String,
    onTagsTextChange: (String) -> Unit,
    content: TextFieldValue,
    onContentChange: (TextFieldValue) -> Unit,
    importing: Boolean,
    imageSupported: Boolean,
    onInsertImage: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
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
                onValueChange = onTitleChange,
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
                    text = I18n.t("标题", "Title"),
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
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            InsertImageButton(importing = importing, onClick = onInsertImage)
            Text(
                text = if (imageSupported) {
                    I18n.t("Markdown · 图片会复制到应用数据目录", "Markdown · images are copied to the app data folder")
                } else {
                    I18n.t("Markdown · 当前平台暂不支持插入图片", "Markdown · image insertion is not supported on this platform")
                },
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }

        // 格式栏：手机没有 Ctrl+B，这里是同样的操作。写正文时它就在下方一行，随手可点。
        MarkdownFormatBar(
            enabled = true,
            onFormat = { format ->
                val edit = format.apply(content.text, content.selection.start, content.selection.end)
                onContentChange(TextFieldValue(edit.text, TextRange(edit.selStart, edit.selEnd)))
            },
            modifier = Modifier.padding(top = 2.dp)
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            // 所见即所得：语法符号只在光标所在行显示，其余行给出真实排版效果。
            MarkdownLiveField(
                value = content,
                onValueChange = onContentChange,
                modifier = Modifier.fillMaxSize(),
                placeholder = I18n.t("从这里开始写…\n用 # 开标题、- 开列表，回车会自动续写；「插入图片」可添加本地图片。", "Start writing…\nUse # for headings and - for lists; Enter continues them. \"Insert image\" adds local images.")
            )
        }
    }
}

@Composable
internal fun PreviewBody(
    innerPadding: PaddingValues,
    title: String,
    tags: List<String>,
    body: String,
    imageStore: ImageStore
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.xl, vertical = Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        Text(
            text = title.ifBlank { I18n.t("无标题", "Untitled") },
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            color = scheme.onSurface
        )
        if (tags.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                tags.forEach { tag -> PreviewTag(tag) }
            }
        }
        if (body.isBlank()) {
            Text(
                text = I18n.t("还没有内容，切回「编辑」开始写。", "Nothing here yet. Switch back to Edit to start writing."),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
        } else {
            MarkdownBody(
                body = body,
                modifier = Modifier.fillMaxWidth(),
                imageStore = imageStore
            )
        }
        Spacer(modifier = Modifier.padding(bottom = Spacing.lg))
    }
}

@Composable
private fun PreviewTag(text: String) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(50),
        color = scheme.surfaceContainerHigh
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun InsertImageButton(importing: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = !importing,
        shape = RoundedCornerShape(50),
        color = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AppIcon(
                kind = AppIconKind.Plus,
                size = 12.dp,
                tint = scheme.onSurfaceVariant
            )
            Text(
                text = if (importing) I18n.t("正在插入…", "Inserting…") else I18n.t("插入图片", "Insert image"),
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

/** 独立模式条：左侧说明当前编辑的是 Markdown，右侧是编辑/预览切换。 */
@Composable
private fun EditorModeBar(mode: EditorMode, onChange: (EditorMode) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(kind = AppIconKind.Sparkle, size = IconSize.sm, tint = scheme.primary)
            Spacer(modifier = Modifier.padding(horizontal = 3.dp))
            Text(
                text = if (mode == EditorMode.Preview) I18n.t("预览效果", "Preview") else I18n.t("Markdown 编辑", "Markdown editor"),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant
            )
        }
        EditorModeToggle(mode = mode, onChange = onChange)
    }
}

@Composable
private fun EditorModeToggle(mode: EditorMode, onChange: (EditorMode) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(scheme.surfaceContainerHigh)
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        EditorMode.entries.forEach { item ->
            val selected = item == mode
            Surface(
                onClick = { onChange(item) },
                shape = RoundedCornerShape(50),
                color = if (selected) scheme.primary else Color.Transparent,
                contentColor = if (selected) scheme.onPrimary else scheme.onSurfaceVariant
            ) {
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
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
            text = I18n.t("保存", "Save"),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp)
        )
    }
}

@Composable
private fun EditorFooter(charCount: Int, updatedLabel: String, sourceLabel: String? = null) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = scheme.surfaceContainerLow,
        shape = RoundedCornerShape(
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
            if (sourceLabel != null) {
                // 导入草稿时标明来源：用户知道这一条还没有回写原文件（D19）。
                Text(
                    text = I18n.t("  ·  来自 ${middleEllipsize(sourceLabel, 28)}", "  ·  From ${middleEllipsize(sourceLabel, 28)}"),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = I18n.t("$charCount 字", "$charCount chars"),
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant
            )
        }
    }
}

/** 编辑 / 预览两种模式。 */
private enum class EditorMode(val label: String) {
    Edit(I18n.t("编辑", "Edit")),
    Preview(I18n.t("预览", "Preview"))
}

/** 把「方法, 笔记法」这样的输入解析成标签列表。 */
private fun parseTags(raw: String): List<String> =
    raw.split(',', '，')
        .map { it.trim().removePrefix("#") }
        .filter { it.isNotEmpty() }
        .distinct()

/** 状态栏字数按 Unicode code point 计（中文每字 1，emoji 也不算 2）。 */
internal fun codePointLength(text: String): Int {
    var count = 0
    var index = 0
    while (index < text.length) {
        val isPair = text[index].isHighSurrogate() &&
            index + 1 < text.length &&
            text[index + 1].isLowSurrogate()
        index += if (isPair) 2 else 1
        count++
    }
    return count
}

/** 长路径/文件名中间省略：保留头尾，避免状态栏被撑爆。 */
internal fun middleEllipsize(text: String, maxChars: Int): String {
    if (maxChars <= 1 || text.length <= maxChars) return text
    val head = (maxChars - 1) / 2
    val tail = maxChars - 1 - head
    return text.take(head) + "…" + text.takeLast(tail)
}

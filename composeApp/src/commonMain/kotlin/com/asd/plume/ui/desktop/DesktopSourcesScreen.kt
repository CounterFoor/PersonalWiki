package com.asd.plume.ui.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asd.plume.i18n.I18n
import com.asd.plume.platform.nowMillis
import com.asd.plume.ui.components.AppIcon
import com.asd.plume.ui.components.AppIconKind
import com.asd.plume.ui.source.ImportedSource
import com.asd.plume.ui.source.LocalSourceFileService
import com.asd.plume.ui.source.SourceFileService
import com.asd.plume.ui.theme.DesktopMetrics
import com.asd.plume.ui.theme.Radius
import com.asd.plume.wiki.SourceDocument
import com.asd.plume.wiki.WikiRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 资料库（桌面）：左侧资料列表 + 右侧内容区。
 * - PDF：用平台渲染器逐页出图，可翻页、可重新关联本地原文件；
 * - TXT：直接查看并编辑正文，保存回资料库；
 * - 导入：从本地选择 .pdf / .txt 加入资料库（PDF 会抽取文本并按页计数）。
 * 平台能力由 [LocalSourceFileService] 注入；缺省（null）时退化为文本摘录浏览。
 */
@Composable
internal fun DesktopSourcesScreen(repository: WikiRepository, onBack: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val sources by repository.observeSources().collectAsState(initial = emptyList())
    val service = LocalSourceFileService.current
    val scope = rememberCoroutineScope()
    var selectedId by remember { mutableStateOf<String?>(null) }
    val selected = sources.firstOrNull { it.id == selectedId } ?: sources.firstOrNull()
    var notice by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }

    LaunchedEffect(notice) {
        if (notice != null) {
            kotlinx.coroutines.delay(3200)
            notice = null
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(scheme.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(DesktopMetrics.headerHeight)
                .padding(start = DesktopMetrics.railPadding, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DesktopIconButton(kind = AppIconKind.Back, onClick = onBack, contentDescription = I18n.t("返回", "Back"))
            Spacer(Modifier.width(4.dp))
            Text(I18n.t("资料库", "Sources"), style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
            Spacer(Modifier.width(10.dp))
            Text(
                text = I18n.t("PDF 预览 · TXT 查看与编辑 · ${sources.size} 份", "PDF preview · TXT view & edit · ${sources.size} files"),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (notice != null) {
                Text(
                    text = notice!!,
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.primary,
                    maxLines = 1,
                    modifier = Modifier.padding(end = 12.dp)
                )
            }
            DesktopPrimaryButton(
                text = if (importing) I18n.t("正在导入…", "Importing…") else I18n.t("导入文件", "Import file"),
                onClick = {
                    val path = service?.pickFile(listOf("pdf", "txt")) ?: return@DesktopPrimaryButton
                    importing = true
                    scope.launch {
                        val imported = withContext(Dispatchers.Default) { service.importFile(path) }
                        importing = false
                        if (imported == null) {
                            notice = I18n.t("无法读取该文件", "Could not read this file")
                        } else {
                            val id = "import-" + imported.filename.substringBeforeLast('.').lowercase()
                                .replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "source" } +
                                "-" + (nowMillis() % 100000)
                            repository.upsertSource(
                                SourceDocument(
                                    id = id,
                                    filename = imported.filename,
                                    fileType = imported.fileType,
                                    pageCount = imported.pageCount,
                                    content = imported.content,
                                    annotationsText = "",
                                    tags = emptyList(),
                                    updatedAt = nowMillis()
                                )
                            )
                            if (imported.pdfPath != null) service.linkPdf(id, imported.pdfPath)
                            selectedId = id
                            notice = I18n.t("已导入 ${imported.filename}", "Imported ${imported.filename}")
                        }
                    }
                },
                enabled = service != null && !importing,
                icon = AppIconKind.Plus
            )
        }
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.55f))
        Row(modifier = Modifier.fillMaxSize()) {
            // ---- left: source list ----
            Column(
                modifier = Modifier.width(320.dp).fillMaxHeight()
                    .background(scheme.surfaceContainerLow)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp, horizontal = 6.dp)
            ) {
                DesktopSectionLabel(text = I18n.t("全部资料", "All sources"), trailing = "${sources.size}")
                if (sources.isEmpty()) {
                    Text(
                        text = I18n.t("还没有资料。点右上角「导入文件」添加 PDF 或 TXT。", "No sources yet. Use \"Import file\" to add a PDF or TXT."),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp)
                    )
                }
                sources.forEach { source ->
                    SourceRow(
                        source = source,
                        selected = source.id == selected?.id,
                        linkedPdf = service?.linkedPdf(source.id) != null,
                        onClick = { selectedId = source.id }
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = I18n.t("PDF 会按页渲染原文件；文字抽取后用于引用与搜索。", "PDFs are rendered page by page; extracted text powers citations and search."),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
            Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(scheme.outlineVariant.copy(alpha = 0.55f)))
            // ---- right: detail ----
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                val current = selected
                if (current == null) {
                    Text(
                        text = I18n.t("从左侧选择一份资料", "Pick a source on the left"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.Center)
                    )
                } else if (current.fileType.equals("pdf", ignoreCase = true)) {
                    SourcePdfPane(
                        source = current,
                        service = service,
                        onPickLinked = { path -> service?.linkPdf(current.id, path) },
                        onSetNotice = { notice = it }
                    )
                } else {
                    SourceTextPane(
                        source = current,
                        service = service,
                        onSave = { text ->
                            scope.launch {
                                repository.upsertSource(current.copy(content = text, updatedAt = nowMillis()))
                                notice = I18n.t("已保存 ${current.filename}", "Saved ${current.filename}")
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SourceRow(source: SourceDocument, selected: Boolean, linkedPdf: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val isPdf = source.fileType.equals("pdf", ignoreCase = true)
    val badgeBg = if (isPdf) scheme.secondaryContainer else scheme.surfaceContainerHighest
    val badgeFg = if (isPdf) scheme.onSecondaryContainer else scheme.onSurfaceVariant
    DesktopRow(
        onClick = onClick,
        selected = selected,
        selectedContainer = scheme.surface,
        selectedBorder = true,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
    ) {
        Box(
            modifier = Modifier.size(width = 36.dp, height = 26.dp).clip(RoundedCornerShape(7.dp)).background(badgeBg),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = source.fileType.uppercase().take(4),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp),
                color = badgeFg
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = source.filename,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (selected) scheme.primary else scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = buildString {
                    append(if (isPdf) I18n.t("${source.pageCount} 页", "${source.pageCount} pages") else I18n.t("纯文本", "Plain text"))
                    if (source.tags.isNotEmpty()) append(" · ").append(source.tags.joinToString(" ") { "#$it" })
                    if (isPdf && linkedPdf) append(I18n.t(" · 已关联原文件", " · linked to original"))
                },
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp, lineHeight = 17.sp),
                color = scheme.onSurfaceVariant.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

@Composable
private fun SourcePdfPane(
    source: SourceDocument,
    service: SourceFileService?,
    onPickLinked: (String) -> Unit,
    onSetNotice: (String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val svc = service
    var linkedPath by remember(source.id) { mutableStateOf(svc?.linkedPdf(source.id)) }
    var linkError by remember(source.id) { mutableStateOf<String?>(null) }
    val linked = linkedPath
    val pageCount = if (svc != null && svc.supportsPdfPreview && linked != null) {
        remember(linked) { runCatching { svc.pdfPageCount(linked) }.getOrDefault(0) }
    } else 0
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 20.dp)) {
        Text(
            text = source.filename,
            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 26.sp, fontWeight = FontWeight.SemiBold, lineHeight = 34.sp),
            color = scheme.onSurface
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            MetaChip("PDF")
            Spacer(Modifier.width(8.dp))
            Text(
                text = I18n.t("${source.pageCount} 页", "${source.pageCount} pages") + if (source.tags.isNotEmpty()) " · " + source.tags.joinToString(" ") { "#$it" } else "",
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(16.dp))
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.55f))
        Spacer(Modifier.height(16.dp))

        val path = linkedPath
        if (service != null && service.supportsPdfPreview && path != null && pageCount > 0) {
            PdfPageView(service = service, path = path, pageCount = pageCount)
        } else {
            Column(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md))
                    .background(scheme.surfaceContainerLow).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (linkError != null) {
                    Text(linkError!!, style = MaterialTheme.typography.bodySmall, color = scheme.error)
                }
                if (path != null) {
                    Text(
                        text = I18n.t("关联的 PDF 无法打开（文件可能已移动或损坏）。", "The linked PDF cannot be opened (the file may have moved or be damaged)."),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.error
                    )
                }
                Text(
                    text = if (path == null) I18n.t("这份 PDF 还没有关联本地原文件。关联后可以在这里直接翻页预览。", "This PDF is not linked to a local file yet. Link it to preview its pages here.") else I18n.t("点下面按钮重新选择这份 PDF 的原文件。", "Use the button below to pick the original PDF again."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DesktopPrimaryButton(
                        text = if (path == null) I18n.t("选择本地 PDF", "Choose local PDF") else I18n.t("重新关联 PDF", "Relink PDF"),
                        icon = AppIconKind.Source,
                        onClick = {
                            val chosen = service?.pickFile(listOf("pdf")) ?: return@DesktopPrimaryButton
                            val pages = runCatching { service.pdfPageCount(chosen) }.getOrDefault(0)
                            if (pages <= 0) {
                                onSetNotice(I18n.t("这个文件打不开", "Cannot open this file"))
                                linkError = I18n.t("选中的文件不是有效的 PDF。", "The selected file is not a valid PDF.")
                            } else {
                                service.linkPdf(source.id, chosen)
                                linkedPath = chosen
                                linkError = null
                                onPickLinked(chosen)
                                onSetNotice(I18n.t("已关联 ${chosen.substringAfterLast('\\').substringAfterLast('/')}", "Linked ${chosen.substringAfterLast('\\').substringAfterLast('/')}"))
                            }
                        },
                        enabled = service?.supportsPdfPreview == true
                    )
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        DesktopSectionLabel(text = I18n.t("文字摘录", "Text excerpt"), trailing = I18n.t("用于引用与搜索", "Used for citations and search"))
        Text(
            text = source.content.ifBlank { I18n.t("（未抽取到文字，可能是扫描件）", "(No text extracted; it may be a scanned document)") },
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 2.dp, vertical = 6.dp)
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun MetaChip(text: String) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(scheme.secondaryContainer)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp),
            color = scheme.onSecondaryContainer
        )
    }
}

@Composable
private fun PdfPageView(service: SourceFileService, path: String, pageCount: Int) {
    val scheme = MaterialTheme.colorScheme
    var page by remember(path) { mutableStateOf(0) }
    var bitmap by remember(path) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(path) { mutableStateOf(false) }
    var widthPx by remember { mutableStateOf(0) }
    val density = LocalDensity.current

    LaunchedEffect(path, page, widthPx) {
        bitmap = null
        failed = false
        val bytes = withContext(Dispatchers.Default) {
            runCatching { service.renderPdfPage(path, page, widthPx) }.getOrNull()
        }
        val bmp = bytes?.let { runCatching { it.decodeToImageBitmap() }.getOrNull() }
        if (bmp == null) failed = true else bitmap = bmp
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DesktopPrimaryButton(
                text = I18n.t("上一页", "Previous"), icon = AppIconKind.Back, filled = false, enabled = page > 0,
                onClick = { page -= 1 }
            )
            Text(
                text = I18n.t("第 ${page + 1} / $pageCount 页", "Page ${page + 1} / $pageCount"),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.widthIn(min = 96.dp).padding(horizontal = 4.dp)
            )
            DesktopPrimaryButton(
                text = I18n.t("下一页", "Next"), icon = AppIconKind.Forward, filled = false, enabled = page < pageCount - 1,
                onClick = { page += 1 }
            )
            Spacer(Modifier.weight(1f))
            Text(I18n.t("原文件预览", "Original preview"), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant.copy(alpha = 0.7f))
        }
        Spacer(Modifier.height(12.dp))
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.sm))
                .background(scheme.surfaceContainerLow)
                .border(1.dp, scheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(Radius.sm))
                .padding(12.dp)
        ) {
            val targetWidth = with(density) { (maxWidth - 24.dp).coerceAtLeast(320.dp).roundToPx() }
            LaunchedEffect(targetWidth) { widthPx = targetWidth }
            val image = bitmap
            when {
                image != null -> Image(
                    bitmap = image,
                    contentDescription = I18n.t("${path.substringAfterLast('\\').substringAfterLast('/')} 第 ${page + 1} 页", "${path.substringAfterLast('\\').substringAfterLast('/')} page ${page + 1}"),
                    modifier = Modifier.fillMaxWidth(),
                    contentScale = ContentScale.FillWidth
                )
                failed -> Text(
                    text = I18n.t("这一页没有渲染出来，可以试试翻到别的页或重新关联文件。", "This page could not be rendered. Try another page or relink the file."),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.error,
                    modifier = Modifier.padding(24.dp)
                )
                else -> Text(
                    text = if (widthPx == 0) I18n.t("正在准备预览…", "Preparing preview…") else I18n.t("正在渲染第 ${page + 1} 页…", "Rendering page ${page + 1}…"),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp)
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun SourceTextPane(source: SourceDocument, service: SourceFileService?, onSave: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var text by remember(source.id) { mutableStateOf(source.content) }
    var savedText by remember(source.id) { mutableStateOf(source.content) }
    var savedAt by remember(source.id) { mutableStateOf(source.updatedAt) }
    val dirty = text != savedText

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = source.filename,
                    style = MaterialTheme.typography.headlineSmall.copy(fontSize = 26.sp, fontWeight = FontWeight.SemiBold, lineHeight = 34.sp),
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MetaChip("TXT")
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = I18n.t("${text.length} 字符", "${text.length} chars") + if (dirty) I18n.t(" · 有未保存的修改", " · Unsaved changes") else I18n.t(" · 已保存", " · Saved"),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (dirty) scheme.primary else scheme.onSurfaceVariant
                    )
                }
            }
            DesktopPrimaryButton(
                text = I18n.t("保存", "Save"),
                onClick = {
                    onSave(text)
                    savedText = text
                    savedAt = nowMillis()
                },
                enabled = dirty,
                icon = AppIconKind.Notes
            )
        }
        Spacer(Modifier.height(16.dp))
        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.55f))
        Spacer(Modifier.height(14.dp))
        Box(
            modifier = Modifier.fillMaxWidth().weight(1f)
                .clip(RoundedCornerShape(Radius.md))
                .background(scheme.surfaceContainerLow)
                .border(1.dp, scheme.outlineVariant.copy(alpha = 0.55f), RoundedCornerShape(Radius.md))
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            if (text.isEmpty()) {
                Text(
                    text = if (service == null) I18n.t("（空文件）", "(Empty file)") else I18n.t("在这里直接编辑正文，改完点右上角「保存」。", "Edit the text here, then click Save."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.72f)
                )
            }
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxSize(),
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14.sp,
                    lineHeight = 24.sp,
                    fontFamily = FontFamily.Monospace,
                    color = scheme.onSurface
                ),
                cursorBrush = SolidColor(scheme.primary)
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = I18n.t("纯文本文件 · 保存后同步到资料库与引用搜索", "Plain text file · saved to the library and citation index"),
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant.copy(alpha = 0.7f)
        )
    }
}

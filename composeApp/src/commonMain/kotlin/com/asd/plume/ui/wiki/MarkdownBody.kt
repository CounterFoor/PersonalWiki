package com.asd.plume.ui.wiki

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.decodeToImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.asd.plume.image.ImageStore
import com.asd.plume.markdown.MdBlock
import com.asd.plume.markdown.MdInline
import com.asd.plume.markdown.mdBlocks
import com.asd.plume.markdown.parseInline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 轻量 markdown 渲染器（KMP 共用，不依赖 WebView）。
 *
 * 渲染 llmwiki 页面规范与羽记笔记里出现的构型：`##` 分节、列表与任务字形、
 * 表格、代码块（含 mermaid）、引用块、脚注，以及独立成行的本地图片引用
 * `![alt](image://<id>)`。刻意不引入 markdown 库：端侧只需要「读得懂」，
 * 不需要完整 CommonMark。
 *
 * [imageStore] 为 null 时图片位置显示占位说明；传了但平台不支持时给诚实提示。
 */
@Composable
fun MarkdownBody(
    body: String,
    modifier: Modifier = Modifier,
    imageStore: ImageStore? = null
) {
    val blocks = mdBlocks(body)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (block in blocks) {
            when (block) {
                is MdBlock.Heading -> {
                    // 每级标题给出清晰的字号/字重/间距差异，预览里一眼能看出层级。
                    val headingStyle = when (block.level) {
                        1 -> MaterialTheme.typography.headlineSmall
                        2 -> MaterialTheme.typography.titleLarge
                        3 -> MaterialTheme.typography.titleMedium
                        4 -> MaterialTheme.typography.titleSmall
                        else -> MaterialTheme.typography.bodyLarge
                    }
                    Text(
                        text = block.text,
                        style = headingStyle,
                        fontWeight = if (block.level <= 3) FontWeight.SemiBold else FontWeight.Medium,
                        modifier = Modifier.padding(top = if (block.level == 1) 16.dp else 10.dp)
                    )
                }

                is MdBlock.Paragraph -> Text(
                    text = inlineMarkdown(block.text),
                    style = MaterialTheme.typography.bodyMedium
                )

                is MdBlock.Bullet -> Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = block.glyph ?: "•",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    Text(
                        text = inlineMarkdown(block.text),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                is MdBlock.Code -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(10.dp)
                ) {
                    if (block.language.isNotBlank()) {
                        Text(
                            text = if (block.language == "mermaid") "关系图（mermaid）" else block.language,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = block.text,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace
                    )
                }

                is MdBlock.Table -> MdTable(block.rows)

                is MdBlock.Quote -> Text(
                    text = inlineMarkdown(block.text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                is MdBlock.Image -> MarkdownImageBlock(
                    id = block.id,
                    alt = block.alt,
                    imageStore = imageStore
                )
            }
        }
    }
}

/**
 * 图片块：异步读回字节并解码。
 *
 * 解码走 `decodeToImageBitmap()`（CMP 自带，Android/Desktop/iOS/鸿蒙都有），
 * 因而不需要引入图片加载库。
 */
@Composable
private fun MarkdownImageBlock(
    id: String,
    alt: String,
    imageStore: ImageStore?
) {
    var bitmap by remember(id) { mutableStateOf<ImageBitmap?>(null) }
    var failure by remember(id) { mutableStateOf<String?>(null) }

    LaunchedEffect(id, imageStore) {
        bitmap = null
        failure = null
        val store = imageStore
        if (store == null) {
            failure = "未接入图片仓库"
            return@LaunchedEffect
        }
        if (!store.isSupported) {
            failure = "当前平台暂不支持显示本地图片"
            return@LaunchedEffect
        }
        val bytes = withContext(Dispatchers.Default) { store.load(id) }
        if (bytes == null || bytes.isEmpty()) {
            failure = "图片已丢失（$id）"
            return@LaunchedEffect
        }
        val decoded = runCatching { withContext(Dispatchers.Default) { bytes.decodeToImageBitmap() } }.getOrNull()
        if (decoded == null) {
            failure = "图片无法解码（$id）"
        } else {
            bitmap = decoded
        }
    }

    val current = bitmap
    if (current != null) {
        Image(
            bitmap = current,
            contentDescription = alt.ifBlank { "笔记图片" },
            contentScale = ContentScale.FillWidth,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
        )
    } else {
        Placeholder(label = failure ?: "图片加载中…")
    }
}

@Composable
private fun Placeholder(label: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 12.dp, vertical = 18.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun MdTable(rows: List<List<String>>) {
    if (rows.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        rows.forEachIndexed { index, cells ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                cells.forEachIndexed { cellIndex, cell ->
                    Text(
                        text = cell,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (index == 0) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.weight(if (cellIndex == 0) 1.2f else 1f)
                    )
                }
            }
        }
    }
}

/**
 * 行内 markdown → AnnotatedString：粗体、斜体、行内代码、链接。
 *
 * 之前段落只做了去链接的纯文本渲染，于是 `**…**` 会原样露出星号；
 * 这里补上最小的行内样式。夹在段落里的图片引用降级成「🖼 alt」文本。
 */
@Composable
private fun inlineMarkdown(raw: String): AnnotatedString {
    val scheme = MaterialTheme.colorScheme
    val spans = parseInline(raw)
    return buildAnnotatedString {
        for (span in spans) {
            when (span) {
                is MdInline.Plain -> append(span.text)
                is MdInline.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                    append(span.text)
                }
                is MdInline.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    append(span.text)
                }
                is MdInline.Code -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) {
                    append(span.text)
                }
                is MdInline.Link -> withStyle(
                    SpanStyle(color = scheme.primary, textDecoration = TextDecoration.Underline)
                ) {
                    append(span.label)
                }
                is MdInline.InlineImage -> append("🖼 ${span.alt}")
            }
        }
    }
}

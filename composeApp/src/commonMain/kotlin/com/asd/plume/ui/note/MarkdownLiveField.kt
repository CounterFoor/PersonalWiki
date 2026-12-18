package com.asd.plume.ui.note

import com.asd.plume.i18n.I18n
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asd.plume.markdown.LiveKind
import com.asd.plume.markdown.LivePlan
import com.asd.plume.markdown.LiveRun
import com.asd.plume.markdown.MarkdownFormat
import com.asd.plume.markdown.MarkdownTyping
import com.asd.plume.markdown.livePlan

/**
 * 「所见即所得」的 Markdown 编辑框。
 *
 * 文本永远是原始 Markdown（保存、撤销、输入法、选区都不变），只在绘制时把
 * `## `、`**`、`` ` ``、`[]()` 这些语法符号换成排版效果——行内样式作用于文字本身，
 * 块级语法符号在**非光标行隐藏、光标行显示**，这就是 Typora 的核心手感。
 *
 * 另外两处「打字手感」由 [com.asd.plume.markdown.MarkdownTyping] 提供：
 * 回车续写列表 / 引用、括号与反引号配对并跳过闭合符。都是纯函数，有单测。
 */

/** 行内 / 块级样式表：由主题算出一次，随文字滚动复用。 */
@Immutable
internal class LiveTextStyles(
    val heading: List<TextStyle>,
    val bold: SpanStyle,
    val italic: SpanStyle,
    val code: SpanStyle,
    val link: SpanStyle,
    val quote: SpanStyle,
    val marker: SpanStyle,
    val hidden: SpanStyle,
    val fence: SpanStyle,
    val dim: SpanStyle,
) {
    fun forRun(run: LiveRun): SpanStyle? = when (run.kind) {
        // 纯段落不需要样式（这种情况下编辑框根本不会走变换）
        LiveKind.Plain -> null
        LiveKind.Heading -> heading.getOrNull(run.level.coerceIn(1, heading.lastIndex))?.toSpanStyle()
        LiveKind.Bold -> bold
        LiveKind.Italic -> italic
        LiveKind.InlineCode -> code
        LiveKind.LinkLabel -> link
        LiveKind.ListMarker -> marker
        LiveKind.QuoteMarker -> marker
        LiveKind.QuoteText -> quote
        LiveKind.CodeBlock -> code
        LiveKind.Fence -> fence
        LiveKind.Dim -> dim
        LiveKind.MarkerHidden -> hidden
        LiveKind.MarkerVisible -> marker
    }
}

/**
 * 用主题构造样式表。
 *
 * 字号阶梯比阅读视图更「文档化」：H1 28sp、H2 23sp、H3 19sp，正文 16sp / 行高 30sp，
 * 让长文在编辑器里就有排版呼吸感，而不是一屏等宽小字。
 */
@Composable
internal fun rememberLiveTextStyles(): LiveTextStyles {
    val scheme = MaterialTheme.colorScheme
    return remember(scheme) {
        fun heading(size: Int) = TextStyle(
            fontSize = size.sp,
            lineHeight = (size * 1.32f).sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.2).sp,
            color = scheme.onSurface
        )
        LiveTextStyles(
            heading = listOf(TextStyle.Default, heading(28), heading(23), heading(19), heading(17), heading(16), heading(15)),
            bold = SpanStyle(fontWeight = FontWeight.SemiBold),
            italic = SpanStyle(fontStyle = FontStyle.Italic),
            code = SpanStyle(
                fontFamily = FontFamily.Monospace,
                background = scheme.surfaceContainerHigh,
                color = scheme.onSurface
            ),
            link = SpanStyle(color = scheme.primary, textDecoration = TextDecoration.Underline),
            quote = SpanStyle(color = scheme.onSurfaceVariant, fontStyle = FontStyle.Italic),
            marker = SpanStyle(color = scheme.onSurfaceVariant.copy(alpha = 0.55f), fontSize = 14.sp),
            // 隐藏而不是删除：文本不变，光标位置与选区因此始终一一对应。
            hidden = SpanStyle(color = Color.Transparent, fontSize = 1.sp),
            fence = SpanStyle(
                color = scheme.onSurfaceVariant.copy(alpha = 0.6f),
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp
            ),
            dim = SpanStyle(
                color = scheme.onSurfaceVariant.copy(alpha = 0.65f),
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp
            )
        )
    }
}

private class LiveTransformation(
    private val plan: LivePlan,
    private val styles: LiveTextStyles
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val builder = AnnotatedString.Builder(text)
        for (run in plan.runs) {
            val start = run.start.coerceIn(0, text.length)
            val end = run.end.coerceIn(start, text.length)
            if (end <= start) continue
            styles.forRun(run)?.let { builder.addStyle(it, start, end) }
        }
        // 隐藏符号用的是「透明 + 极小字号」，字符数没变，偏移映射就是恒等。
        return TransformedText(builder.toAnnotatedString(), OffsetMapping.Identity)
    }
}

/**
 * 编辑框本体。[value] / [onValueChange] 与普通 `BasicTextField` 一致。
 *
 * [onFormat] 非空时启用桌面快捷键（Ctrl+B / I / E / K、Alt+1~3 等）；
 * 移动端没有硬件键盘，靠 [MarkdownFormatBar]。
 */
@Composable
internal fun MarkdownLiveField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge.copy(
        fontSize = 16.sp,
        lineHeight = 30.sp,
        letterSpacing = 0.1.sp
    ),
    placeholder: String? = null,
    enabled: Boolean = true,
    onFormat: ((MarkdownFormat) -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    val styles = rememberLiveTextStyles()
    val plan = remember(value.text, value.selection) {
        livePlan(value.text, value.selection.start, value.selection.end)
    }
    // 整篇都是纯段落时不做任何变换：这是长文连续打字时不掉帧的关键。
    val transformation = remember(plan, styles) {
        if (plan.plain) VisualTransformation.None else LiveTransformation(plan, styles)
    }

    // 重新抛出一个「已处理自动配对」的版本：这一层不改变业务状态，只补全一次输入。
    val handleChange: (TextFieldValue) -> Unit = { next ->
        val edit = if (enabled && next.selection.collapsed) {
            MarkdownTyping.afterChange(
                oldText = value.text,
                newText = next.text,
                cursor = next.selection.end,
                composing = next.composition != null
            )
        } else {
            null
        }
        onValueChange(
            if (edit != null) TextFieldValue(edit.text, TextRange(edit.cursor))
            else next
        )
    }

    // 快捷键只在桌面（有硬件键盘）上真正触发；移动端 onFormat 传 null 即可。
    val keyModifier = if (onFormat != null) {
        Modifier.onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown || !event.isCtrlPressed) return@onPreviewKeyEvent false
            val action = when {
                event.isAltPressed && event.key == Key.One -> MarkdownFormat.H1
                event.isAltPressed && event.key == Key.Two -> MarkdownFormat.H2
                event.isAltPressed && event.key == Key.Three -> MarkdownFormat.H3
                event.key == Key.B -> MarkdownFormat.Bold
                event.key == Key.I -> MarkdownFormat.Italic
                event.key == Key.E -> MarkdownFormat.Code
                event.key == Key.K -> MarkdownFormat.InlineLink
                else -> null
            }
            if (action == null) {
                false
            } else {
                onFormat(action)
                true
            }
        }
    } else {
        Modifier
    }

    Box(modifier = modifier.then(keyModifier)) {
        BasicTextField(
            value = value,
            onValueChange = handleChange,
            modifier = Modifier.fillMaxSize(),
            enabled = enabled,
            textStyle = textStyle.copy(color = scheme.onSurface),
            cursorBrush = SolidColor(scheme.primary),
            visualTransformation = transformation
        )
        if (placeholder != null && value.text.isEmpty()) {
            Text(
                text = placeholder,
                style = textStyle,
                color = scheme.onSurfaceVariant.copy(alpha = 0.45f)
            )
        }
    }
}

/**
 * 格式栏：移动端没有 Ctrl+B，靠这一排小按钮完成同样的操作。
 * 文案用字形而不是新画图标，保持「零图标依赖」的既有约定。
 */
@Composable
internal fun MarkdownFormatBar(
    enabled: Boolean,
    onFormat: (MarkdownFormat) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FormatButton("B", I18n.t("加粗", "Bold"), enabled, FontWeight.Bold) { onFormat(MarkdownFormat.Bold) }
        FormatButton("I", I18n.t("斜体", "Italic"), enabled, FontWeight.Normal, italic = true) { onFormat(MarkdownFormat.Italic) }
        FormatButton("</>", I18n.t("行内代码", "Inline code"), enabled, FontWeight.Normal, mono = true) { onFormat(MarkdownFormat.Code) }
        FormatButton(I18n.t("链接", "Link"), I18n.t("插入链接", "Insert link"), enabled, FontWeight.Normal) { onFormat(MarkdownFormat.InlineLink) }
        FormatSeparator()
        FormatButton("H1", I18n.t("一级标题", "Heading 1"), enabled, FontWeight.SemiBold) { onFormat(MarkdownFormat.H1) }
        FormatButton("H2", I18n.t("二级标题", "Heading 2"), enabled, FontWeight.SemiBold) { onFormat(MarkdownFormat.H2) }
        FormatButton("H3", I18n.t("三级标题", "Heading 3"), enabled, FontWeight.SemiBold) { onFormat(MarkdownFormat.H3) }
        FormatSeparator()
        FormatButton("•", I18n.t("无序列表", "Bullet list"), enabled, FontWeight.Bold) { onFormat(MarkdownFormat.Bullet) }
        FormatButton("1.", I18n.t("有序列表", "Numbered list"), enabled, FontWeight.Normal) { onFormat(MarkdownFormat.Numbered) }
        FormatButton("☑", I18n.t("待办", "Task"), enabled, FontWeight.Normal) { onFormat(MarkdownFormat.Task) }
        FormatButton("❝", I18n.t("引用", "Quote"), enabled, FontWeight.Bold) { onFormat(MarkdownFormat.Quote) }
    }
}

@Composable
private fun RowScope.FormatSeparator() {
    Box(
        modifier = Modifier
            .padding(horizontal = 2.dp)
            .width(1.dp)
            .height(16.dp)
            .background(MaterialTheme.colorScheme.outlineVariant)
    )
}

@Composable
private fun FormatButton(
    label: String,
    description: String,
    enabled: Boolean,
    weight: FontWeight,
    italic: Boolean = false,
    mono: Boolean = false,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        color = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurfaceVariant,
        modifier = Modifier.semantics { contentDescription = description }
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = weight,
            fontStyle = if (italic) FontStyle.Italic else null,
            fontFamily = if (mono) FontFamily.Monospace else null,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

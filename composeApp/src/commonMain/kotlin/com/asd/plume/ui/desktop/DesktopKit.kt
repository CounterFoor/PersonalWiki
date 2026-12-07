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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asd.plume.ui.components.AppIcon
import com.asd.plume.ui.components.AppIconKind
import com.asd.plume.ui.theme.Border
import com.asd.plume.ui.theme.DesktopMetrics
import com.asd.plume.ui.theme.Radius
import com.asd.plume.ui.theme.Spacing

/**
 * 桌面工作区的「空格与光标」层。
 *
 * 桌面和手机不一样的地方，多数不是配色，而是**指针反馈**：悬停要有回应、
 * 行要能被精确点中、栏头要对齐成一条线。这里把这套细节收成几个原语，
 * 三个栏都从这里取，才不会各画一套圆角和内距。
 */

/** 桌面行：悬停浅底、选中主色浅底 + 左侧 3dp 指示条；不画点击涟漪（桌面不需要）。 */
@Composable
internal fun DesktopRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(Radius.xs),
    contentPadding: PaddingValues = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
    content: @Composable RowScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val background = when {
        selected -> scheme.primary.copy(alpha = 0.12f)
        hovered && enabled -> scheme.onSurface.copy(alpha = 0.045f)
        else -> Color.Transparent
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .then(
                if (selected) {
                    Modifier.drawBehind {
                        drawRoundRect(
                            color = scheme.primary,
                            topLeft = Offset(0f, size.height * 0.24f),
                            size = Size(Border.accent.toPx(), size.height * 0.52f),
                            cornerRadius = CornerRadius(2.dp.toPx())
                        )
                    }
                } else {
                    Modifier
                }
            )
            .hoverable(interaction, enabled = enabled)
            .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/** 侧栏/信息栏里的小节标题：全大写感的微型标签，靠字距而不是字号区分层级。 */
@Composable
internal fun DesktopSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    trailing: String? = null
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 18.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
            color = scheme.onSurfaceVariant.copy(alpha = 0.72f)
        )
        if (trailing != null) {
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
        }
    }
}

/** 图标按钮：悬停有浅底，按下不再缩放；桌面工具条统一用它。 */
@Composable
internal fun DesktopIconButton(
    kind: AppIconKind,
    onClick: () -> Unit,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .size(DesktopMetrics.iconButton)
            .clip(RoundedCornerShape(Radius.xs))
            .background(if (hovered) scheme.onSurface.copy(alpha = 0.06f) else Color.Transparent)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        AppIcon(kind = kind, size = 16.dp, tint = tint)
    }
    if (contentDescription != null) {
        // 桌面没有读屏依赖，参数保留是为了调用点可读；不做额外语义。
    }
}

/** 工具条上的主按钮（保存 / 新建）：胶囊形、悬停加深。 */
@Composable
internal fun DesktopPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: AppIconKind? = null,
    filled: Boolean = true
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val scheme = MaterialTheme.colorScheme
    val container = when {
        !enabled -> scheme.surfaceContainerHigh
        filled && hovered -> scheme.primary.copy(alpha = 0.88f)
        filled -> scheme.primary
        hovered -> scheme.onSurface.copy(alpha = 0.07f)
        else -> Color.Transparent
    }
    val content = when {
        !enabled -> scheme.onSurfaceVariant.copy(alpha = 0.6f)
        filled -> scheme.onPrimary
        else -> scheme.onSurfaceVariant
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(container)
            .hoverable(interaction, enabled = enabled)
            .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (icon != null) {
            AppIcon(kind = icon, size = 13.dp, tint = content)
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = content,
            maxLines = 1
        )
    }
}

/**
 * 桌面搜索框：比手机端的胶囊更「扁平」——40dp 高、10dp 圆角、细描边，
 * 聚焦时描边转主色并在外面套一圈 3dp 的主色光环。搜索是列表页的高频动作，
 * 值得一个明确的焦点提示。
 */
@Composable
internal fun DesktopSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    val borderColor = when {
        focused -> scheme.primary
        else -> scheme.outlineVariant.copy(alpha = 0.9f)
    }
    val ring = 3.dp
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            // 光环画在 clip 之前：它要落在输入框外面，而不是被圆角裁掉。
            .drawBehind {
                if (!focused) return@drawBehind
                drawRoundRect(
                    color = scheme.primary.copy(alpha = 0.16f),
                    topLeft = Offset(-ring.toPx(), -ring.toPx()),
                    size = Size(size.width + ring.toPx() * 2, size.height + ring.toPx() * 2),
                    cornerRadius = CornerRadius((Radius.sm + ring).toPx())
                )
            }
            .clip(RoundedCornerShape(Radius.sm))
            .background(if (focused) scheme.surface else scheme.surfaceContainerLow)
            .border(Border.hairline, borderColor, RoundedCornerShape(Radius.sm))
            .padding(start = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AppIcon(
            kind = AppIconKind.Search,
            size = 15.dp,
            tint = if (focused) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.8f)
        )
        Box(modifier = Modifier.weight(1f)) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
                cursorBrush = SolidColor(scheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {})
            )
            if (value.isBlank()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (value.isNotBlank()) {
            DesktopIconButton(
                kind = AppIconKind.Close,
                onClick = { onValueChange("") },
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

/**
 * 阅读列：正文永远限宽并居中。
 *
 * 三栏窗口里详情区最宽能到 900dp 以上，行一长就很难读；这里把「读的部分」
 * 收进一条固定宽度的竖带，宽窗口留白、窄窗口自然收窄。
 */
@Composable
internal fun ReadingColumn(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = DesktopMetrics.readingMaxWidth)
                .fillMaxWidth()
                .padding(horizontal = DesktopMetrics.readingPadding)
        ) {
            content()
        }
    }
}

/** 信息栏里的「数字 + 说明」：数字用 titleMedium，说明用微型标签。 */
@Composable
internal fun DesktopStat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
            maxLines = 1
        )
    }
}

/** 信息栏的键值行：左边标签、右边值，行间用极淡的分隔线。 */
@Composable
internal fun DesktopKeyValue(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth().padding(vertical = 7.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 150.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    }
}

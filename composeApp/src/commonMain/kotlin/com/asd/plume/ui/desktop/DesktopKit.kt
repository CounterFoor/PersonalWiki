package com.asd.plume.ui.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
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
import com.asd.plume.ui.theme.Motion
import com.asd.plume.ui.theme.Radius
import com.asd.plume.ui.theme.Spacing

/**
 * 桌面工作区的「纸与墨」层。
 *
 * v2 的视觉语言只有三件事：**画布上的纸面**、**墨色的字**、**一线靛蓝**。
 * - 纸面（[PaperSheet]）浮在画布上，靠柔和投影与发丝描边分层，不再用整屏竖线把窗口切碎；
 * - 交互原语（行、按钮、搜索框）以「8~12dp 圆角 + 轻悬停」统一，不再混用胶囊与直角；
 * - 颜色只从 MaterialTheme 取，深浅主题共用一套几何。
 */

/**
 * 纸面：一张浮在画布上的白纸。
 *
 * 浅色主题用偏靛的柔和投影 + 一圈发丝边；深色主题投影几乎不可见，改用描边分层。
 */
@Composable
internal fun PaperSheet(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(Radius.card),
    content: @Composable () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.25f
    val shadowColor = scheme.primary.copy(alpha = 0.16f)
    val hairline = if (dark) scheme.outlineVariant.copy(alpha = 0.55f) else Color(0xFFE4E9F4)
    Box(
        modifier = modifier
            .then(
                if (dark) {
                    Modifier
                } else {
                    Modifier.shadow(
                        elevation = 14.dp,
                        shape = shape,
                        clip = false,
                        ambientColor = shadowColor,
                        spotColor = shadowColor
                    )
                }
            )
            .clip(shape)
            .background(scheme.surface)
            .border(Border.hairline, hairline, shape),
        propagateMinConstraints = true
    ) {
        content()
    }
}

/** 桌面行：悬停浅底、选中主色浅底 + 左侧 3dp 指示条；不画点击涟漪（桌面不需要）。 */
@Composable
internal fun DesktopRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(Radius.sm),
    contentPadding: PaddingValues = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
    selectedContainer: Color? = null,
    showIndicator: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val target = when {
        selected -> selectedContainer ?: scheme.primary.copy(alpha = 0.10f)
        pressed && enabled -> scheme.onSurface.copy(alpha = 0.09f)
        hovered && enabled -> scheme.onSurface.copy(alpha = 0.05f)
        else -> Color.Transparent
    }
    val background by animateColorAsState(
        targetValue = target,
        animationSpec = tween(Motion.Fast, easing = Motion.Ease),
        label = "desktopRow"
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .then(
                if (selected && showIndicator) {
                    Modifier.drawBehind {
                        drawRoundRect(
                            color = scheme.primary,
                            topLeft = Offset(0f, (size.height - 16.dp.toPx()) / 2f),
                            size = Size(Border.accent.toPx() - 0.5.dp.toPx(), 16.dp.toPx()),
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

/** 侧栏/信息栏里的小节标题：微型标签，靠字距而不是字号区分层级。 */
@Composable
internal fun DesktopSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    trailing: String? = null
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 20.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, letterSpacing = 1.4.sp),
            color = scheme.onSurfaceVariant.copy(alpha = 0.68f)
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

/** 小计数徽标：侧栏和列表头的数字都收进这枚 6dp 圆角的浅底里。 */
@Composable
internal fun DesktopCount(text: String, highlighted: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(
                if (highlighted) scheme.primary.copy(alpha = 0.12f)
                else scheme.onSurface.copy(alpha = 0.055f)
            )
            .padding(horizontal = 6.dp, vertical = 1.5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
            color = if (highlighted) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.85f),
            maxLines = 1
        )
    }
}

/** 图标按钮：悬停有浅底，按下不再缩放；桌面工具条统一用它。 */
@Composable
internal fun DesktopIconButton(
    kind: AppIconKind,
    onClick: () -> Unit,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    hoverTint: Color? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val scheme = MaterialTheme.colorScheme
    val resolvedTint = if (hovered && hoverTint != null) hoverTint else tint
    Box(
        modifier = modifier
            .size(DesktopMetrics.iconButton)
            .clip(RoundedCornerShape(Radius.xs))
            .background(
                if (hovered) {
                    if (hoverTint != null) hoverTint.copy(alpha = 0.10f) else scheme.onSurface.copy(alpha = 0.06f)
                } else {
                    Color.Transparent
                }
            )
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        AppIcon(kind = kind, size = 16.dp, tint = resolvedTint)
    }
    if (contentDescription != null) {
        // 桌面没有读屏依赖，参数保留是为了调用点可读；不做额外语义。
    }
}

/**
 * 工具条上的按钮（保存 / 新建）。
 *
 * v2 把胶囊收成 8dp 圆角的小方钮：它和搜索框、行选中、页签共用同一套圆角语言；
 * 悬停时颜色向 onPrimary 轻推 8%，按下再推一档，反馈克制但明确。
 */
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
    val pressed by interaction.collectIsPressedAsState()
    val scheme = MaterialTheme.colorScheme
    val rest = if (filled) scheme.primary else Color.Transparent
    val hoverTarget = if (filled) lerp(scheme.primary, scheme.onPrimary, 0.10f) else scheme.onSurface.copy(alpha = 0.06f)
    val pressTarget = if (filled) lerp(scheme.primary, scheme.onPrimary, 0.18f) else scheme.onSurface.copy(alpha = 0.10f)
    val container by animateColorAsState(
        targetValue = when {
            !enabled -> scheme.onSurface.copy(alpha = 0.055f)
            pressed -> pressTarget
            hovered -> hoverTarget
            else -> rest
        },
        animationSpec = tween(Motion.Fast, easing = Motion.Ease),
        label = "desktopButton"
    )
    val content = when {
        !enabled -> scheme.onSurfaceVariant.copy(alpha = 0.55f)
        filled -> scheme.onPrimary
        else -> scheme.onSurfaceVariant
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(Radius.xs))
            .background(container)
            .hoverable(interaction, enabled = enabled)
            .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (icon != null) {
            AppIcon(kind = icon, size = 13.dp, tint = content)
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (filled) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = content,
            maxLines = 1
        )
    }
}

/**
 * 桌面搜索框：36dp 高、10dp 圆角的浅底输入框。
 *
 * 平时只靠一层浅底和纸面区分；悬停描边微亮，聚焦后底色回到纸白并套一圈主色光环。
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
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val ring = 3.dp
    val fill by animateColorAsState(
        targetValue = if (focused) scheme.surface else scheme.surfaceContainer,
        animationSpec = tween(Motion.Fast, easing = Motion.Ease),
        label = "searchFill"
    )
    // 光环淡入淡出：聚焦时不是「啪」地多出一圈，而是随底色一起浮现
    val ringAlpha by animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = tween(Motion.Fast, easing = Motion.Ease),
        label = "searchRing"
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            // 光环画在 clip 之前：它要落在输入框外面，而不是被圆角裁掉。
            .drawBehind {
                if (ringAlpha <= 0.01f) return@drawBehind
                drawRoundRect(
                    color = scheme.primary.copy(alpha = 0.16f * ringAlpha),
                    topLeft = Offset(-ring.toPx(), -ring.toPx()),
                    size = Size(size.width + ring.toPx() * 2, size.height + ring.toPx() * 2),
                    cornerRadius = CornerRadius((Radius.sm + ring).toPx())
                )
            }
            .clip(RoundedCornerShape(Radius.sm))
            .background(fill)
            .border(
                Border.hairline,
                when {
                    focused -> scheme.primary
                    hovered -> scheme.outline.copy(alpha = 0.55f)
                    else -> Color.Transparent
                },
                RoundedCornerShape(Radius.sm)
            )
            .hoverable(interaction)
            .padding(start = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        AppIcon(
            kind = AppIconKind.Search,
            size = 14.dp,
            tint = if (focused) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.75f)
        )
        Box(modifier = Modifier.weight(1f)) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface, fontSize = 13.sp),
                cursorBrush = SolidColor(scheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {})
            )
            if (value.isBlank()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                    color = scheme.onSurfaceVariant.copy(alpha = 0.68f),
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

/** 信息栏里的「数字 + 说明」：数字用 18sp 半粗，说明用微型标签。 */
@Composable
internal fun DesktopStat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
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
    Column(modifier = modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium, fontSize = 12.5.sp),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 150.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    }
}

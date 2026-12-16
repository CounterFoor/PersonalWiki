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
 * 桌面工作区的「暖纸」层。
 *
 * 整套界面只有一族色：**侧栏、顶栏、索引纸、稿纸**都沿 `background → surfaceContainerLow → surface`
 * 的明度台阶分层，不再出现深色墨栏。浅色是暖沙到暖白，深色沿同一组角色换成暗色阶。
 * - 侧栏（[SideRail]）与背景同色，列表是暖沙色索引纸，详情是暖白稿纸，三者平铺相接，
 *   靠 1dp 发丝线与色温差分层，不再浮起一堆带投影的圆角卡片；
 * - 交互原语（行、按钮、搜索框）以「8~12dp 圆角 + 轻悬停」统一；主按钮是唯一的胶囊；
 * - 详情区仍是纸白底，内容只从 MaterialTheme 取色，深浅主题共用一套几何。
 */

/**
 * 侧栏配色：随主题走。浅色下与背景同色的暖沙，深色主题下比稿纸再暗一档。
 * 这些值只服务侧栏内部（不进入 MaterialTheme），因此不会污染纸面与正文。
 */
internal object SideRail {
    private val dark: Boolean
        @Composable get() = MaterialTheme.colorScheme.background.luminance() < 0.25f

    val background: Color @Composable get() = if (dark) Color(0xFF141311) else MaterialTheme.colorScheme.background
    val text: Color @Composable get() = if (dark) Color(0xFFF0EBE1) else MaterialTheme.colorScheme.onSurface
    val secondary: Color @Composable get() = if (dark) Color(0xFFB9B1A3) else MaterialTheme.colorScheme.onSurfaceVariant
    val faint: Color @Composable get() = if (dark) Color(0xFF8E877A) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.66f)
    val dim: Color @Composable get() = if (dark) Color(0xFF6E685D) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f)
    val hover: Color @Composable get() = if (dark) Color(0x0DFFFFFF) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f)
    val pressed: Color @Composable get() = if (dark) Color(0x1AFFFFFF) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.085f)
    val selected: Color @Composable get() = if (dark) Color(0x17FFFFFF) else MaterialTheme.colorScheme.surface
    val accent: Color @Composable get() = if (dark) Color(0xFF9AA3FF) else MaterialTheme.colorScheme.primary
    val divider: Color @Composable get() = if (dark) Color(0xFF35312C) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    val selectedBorder: Color @Composable get() = if (dark) Color.Transparent else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)
}

/** 侧栏里的一行：浅色下选中项是一张白纸卡（发丝线包边）+ 左侧靛蓝短竖线；深色下沿用白墨叠加。 */
@Composable
internal fun RailRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    dense: Boolean = false,
    content: @Composable RowScope.() -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(Radius.sm)
    val accent = SideRail.accent
    val background = when {
        selected -> SideRail.selected
        pressed -> SideRail.pressed
        hovered -> SideRail.hover
        else -> Color.Transparent
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .then(
                if (selected) Modifier.border(Border.hairline, SideRail.selectedBorder, shape) else Modifier
            )
            .then(
                if (selected) {
                    Modifier.drawBehind {
                        drawRoundRect(
                            color = accent,
                            topLeft = Offset(0f, (size.height - 14.dp.toPx()) / 2f),
                            size = Size(2.4.dp.toPx(), 14.dp.toPx()),
                            cornerRadius = CornerRadius(1.5.dp.toPx())
                        )
                    }
                } else {
                    Modifier
                }
            )
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = if (dense) 5.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/** 侧栏里的小图标钮（品牌区的折叠键）。 */
@Composable
internal fun RailIconButton(
    kind: AppIconKind,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        modifier = modifier
            .size(28.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(if (hovered) SideRail.hover else Color.Transparent)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        AppIcon(kind = kind, size = 15.dp, tint = if (hovered) SideRail.text else SideRail.faint)
    }
}

/**
 * 桌面行：悬停浅底、选中主色浅底 + 左侧短指示条；不画点击涟漪（桌面不需要）。
 *
 * [selectedBorder] 给暖纸上的选中项补一圈发丝线，
 * 免得白底在暖底上只靠明度差显得发虚。
 */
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
    selectedBorder: Boolean = false,
    content: @Composable RowScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val target = when {
        selected -> selectedContainer ?: scheme.primary.copy(alpha = 0.07f)
        pressed && enabled -> scheme.onSurface.copy(alpha = 0.075f)
        hovered && enabled -> scheme.onSurface.copy(alpha = 0.04f)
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
                if (selected && selectedBorder) {
                    Modifier.border(Border.hairline, scheme.outlineVariant.copy(alpha = 0.75f), shape)
                } else {
                    Modifier
                }
            )
            .then(
                if (selected && showIndicator) {
                    Modifier.drawBehind {
                        drawRoundRect(
                            color = scheme.primary,
                            topLeft = Offset(0f, (size.height - 14.dp.toPx()) / 2f),
                            size = Size(Border.accent.toPx() - 0.6.dp.toPx(), 14.dp.toPx()),
                            cornerRadius = CornerRadius(1.5.dp.toPx())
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
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 1.6.sp),
            color = scheme.onSurfaceVariant.copy(alpha = 0.62f)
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

/** 列表头的小计数：只留一个安静的数字，不再套一块浅底徽标。 */
@Composable
internal fun DesktopCount(text: String, highlighted: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
        color = if (highlighted) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.62f),
        maxLines = 1,
        modifier = Modifier.padding(start = 1.dp, top = 1.dp)
    )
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
 * v3 里它是全界面唯一的胶囊钮：实心靛蓝 + 白字，悬停向白轻推 8%，按下再推一档；
 * [filled] = false 时退成幽灵按钮。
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
            .clip(RoundedCornerShape(percent = 50))
            .background(container)
            .hoverable(interaction, enabled = enabled)
            .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 6.dp),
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
 * 平时只靠一层暖浅底和纸面区分；悬停描边微亮，聚焦后底色回到纸白并套一圈主色光环。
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
            .height(38.dp)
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
                    hovered -> scheme.outline.copy(alpha = 0.5f)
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
                    color = scheme.onSurfaceVariant.copy(alpha = 0.62f),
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

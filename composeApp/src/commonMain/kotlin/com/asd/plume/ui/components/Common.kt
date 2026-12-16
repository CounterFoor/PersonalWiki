package com.asd.plume.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asd.plume.ui.theme.Border
import com.asd.plume.ui.theme.IconSize
import com.asd.plume.ui.theme.LocalPlumePalette
import com.asd.plume.ui.theme.LocalReducedMotion
import com.asd.plume.ui.theme.Motion
import com.asd.plume.ui.theme.PlumePalette
import com.asd.plume.ui.theme.pressScale
import com.asd.plume.ui.theme.Radius
import com.asd.plume.ui.theme.Spacing

/**
 * 跨屏幕复用的呈现组件：头图、卡片、搜索框、徽章、分区标题、空态。
 *
 * 这些组件只描述「长什么样」，不包含业务逻辑，方便在笔记/百科/设置之间保持一致。
 * 配色只有两个来源：主题令牌（MaterialTheme.colorScheme）与品牌色（LocalPlumePalette），
 * 组件里不写第三种颜色。
 */

/**
 * 顶部品牌头图：靛蓝渐变 + 图标同款纹样（右上柔光、斜向柔光带、右下速度虚线）。
 *
 * 底色用固定的品牌色，不随主题换色：头图是「品牌时刻」，浅深主题下都应该是同一块靛蓝，
 * 文字与图标固定白色。[header] 是标题上方的一整行（栏目名 + 右侧入口），由调用方自己排。
 */
@Composable
fun HeroHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    stats: List<Pair<String, String>> = emptyList(),
    header: (@Composable RowScope.() -> Unit)? = null
) {
    BrandSurface(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(Radius.hero)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs)
        ) {
            if (header != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    content = header
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.displaySmall,
                color = Color.White
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.84f)
            )
            if (stats.isNotEmpty()) {
                Row(
                    modifier = Modifier.padding(top = Spacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    stats.forEach { (value, label) -> StatPill(value = value, label = label) }
                }
            }
        }
    }
}

/**
 * 品牌底板：靛蓝渐变 + 图标同款纹样。
 *
 * 头图、设置页品牌卡这类「品牌时刻」都从这里取底色：固定用图标的三档蓝，
 * 浅深主题下是同一块靛蓝，上面的文字与图标固定白色。
 */
@Composable
fun BrandSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(Radius.hero),
    content: @Composable () -> Unit
) {
    val palette = LocalPlumePalette.current
    val drift = rememberMotifDrift(enabled = !LocalReducedMotion.current)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        palette.brandDeep,
                        palette.brand,
                        lerp(palette.brand, palette.brandSoft, 0.45f)
                    )
                )
            )
            // drift.value 只在绘制阶段读取：动画每帧只触发重绘
            .drawBehind { drawHeroMotif(palette, drift.value) }
    ) {
        content()
    }
}

/**
 * 头图纹样：三样东西都来自应用图标——背景那条斜向柔光带、纸飞机身后的速度虚线、
 * 以及左上浅、右下深的底纸渐变。透明度压得很低，只做质感，不与文字抢视线。
 *
 * [drift] 是 0~1 的呼吸相位（[rememberMotifDrift] 提供）：让柔光缓慢明灭、速度虚线轻轻后掠，
 * 幅度只有几个百分点——品牌底板因此是「活」的，但不会在余光里抢注意力。
 */
private fun DrawScope.drawHeroMotif(palette: PlumePalette, drift: Float = 0f) {
    val w = size.width
    val h = size.height
    // 三角波再过一次 smoothstep：峰谷处放慢，读起来是「呼吸」而不是来回扫描
    val tri = if (drift < 0.5f) drift * 2f else (1f - drift) * 2f
    val breath = tri * tri * (3f - 2f * tri)

    // 右上角柔光：让渐变有「光从一侧打过来」的方向感
    val glowCenter = Offset(w * 0.94f, h * 0.04f)
    val glowRadius = w * 0.55f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(palette.brandSoft.copy(alpha = 0.22f + 0.10f * breath), Color.Transparent),
            center = glowCenter,
            radius = glowRadius
        ),
        radius = glowRadius,
        center = glowCenter
    )

    // 斜向柔光带：一宽一窄两道，对应图标背景的光带
    val wide = Path().apply {
        moveTo(w * 0.60f, 0f)
        lineTo(w * 0.86f, 0f)
        lineTo(w * 0.58f, h)
        lineTo(w * 0.32f, h)
        close()
    }
    drawPath(wide, Color.White.copy(alpha = 0.07f))
    val narrow = Path().apply {
        moveTo(w * 0.90f, 0f)
        lineTo(w * 0.96f, 0f)
        lineTo(w * 0.68f, h)
        lineTo(w * 0.62f, h)
        close()
    }
    drawPath(narrow, Color.White.copy(alpha = 0.05f))

    // 右下角三道速度虚线：长短递减，对应图标里纸飞机尾迹。
    // 长度随 breath 一起后掠 3dp：像纸飞机在飞，而不是三条静止的刻度。
    val right = w - 18.dp.toPx()
    val stroke = 2.5.dp.toPx()
    val sweep = 3.dp.toPx() * breath
    listOf(34.dp, 22.dp, 12.dp).forEachIndexed { index, length ->
        val y = h - (36.dp.toPx() - index * 10.dp.toPx())
        drawLine(
            color = Color.White.copy(alpha = 0.26f - index * 0.07f),
            start = Offset(right - length.toPx() + sweep * (index + 1) / 3f, y),
            end = Offset(right, y),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}

/**
 * 无限循环的呼吸相位（0→1→0）。头图与品牌卡共用。
 *
 * 周期 9 秒：慢到像是环境光，而不是需要解码的动画。
 *
 * 返回 [State] 而不是 Float：调用方只在 `drawBehind` 里读它，这样每一帧只重绘纹样，
 * 不会让整个头图（含文字与统计胶囊）跟着重组。[enabled] 为 false 时是常量 0，纹样静止。
 * commonMain 里取不到各平台的「减少动态效果」系统开关，所以这里只提供显式开关。
 */
@Composable
fun rememberMotifDrift(enabled: Boolean = true): State<Float> {
    if (!enabled) return remember { mutableStateOf(0f) }
    val transition = rememberInfiniteTransition(label = "motifDrift")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "motifDriftPhase"
    )
}

/** 品牌小标：靛蓝渐变圆角块 + 纸飞机线稿。桌面侧栏头与设置品牌卡共用。 */
@Composable
fun BrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    iconSize: Dp = 16.dp
) {
    val palette = LocalPlumePalette.current
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(Brush.linearGradient(listOf(palette.brandDeep, palette.brand))),
        contentAlignment = Alignment.Center
    ) {
        AppIcon(kind = AppIconKind.Plume, size = iconSize, tint = Color.White)
    }
}

/** 头图上的统计胶囊：半透明底 + 细描边，像一层玻璃。 */
@Composable
fun StatPill(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    container: Color = Color.White.copy(alpha = 0.14f),
    content: Color = Color.White
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = container,
        border = BorderStroke(Border.hairline, content.copy(alpha = 0.22f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = content
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = content.copy(alpha = 0.85f)
            )
        }
    }
}

/**
 * 内容卡片：白面 + 1dp 描边。
 *
 * 浅色主题的底色已经是浅蓝，卡片再叠阴影会显脏；这里统一成「面 + 细线」，
 * 手机 / 桌面 / 鸿蒙三端都靠这一层表达层级。
 */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(Radius.card),
    color: Color = MaterialTheme.colorScheme.surface,
    border: BorderStroke? = BorderStroke(Border.hairline, MaterialTheme.colorScheme.outlineVariant),
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = color,
        border = border,
        content = content
    )
}

/** 胶囊搜索框：左侧放大镜、右侧清除；聚焦时描边转主色。 */
@Composable
fun PillSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onSearch: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    val borderColor by animateColorAsState(
        targetValue = if (focused) scheme.primary.copy(alpha = 0.7f) else scheme.outlineVariant,
        animationSpec = tween(Motion.Fast, easing = Motion.Ease),
        label = "searchBorder"
    )
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CircleShape,
        color = scheme.surface,
        border = BorderStroke(Border.hairline, borderColor)
    ) {
        Row(
            modifier = Modifier
                .height(48.dp)
                .padding(start = Spacing.md, end = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            AppIcon(
                kind = AppIconKind.Search,
                size = IconSize.sm,
                tint = if (focused) scheme.primary else scheme.onSurfaceVariant
            )
            Box(modifier = Modifier.weight(1f)) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier
                        )
                        .onFocusChanged { focused = it.isFocused },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
                    cursorBrush = SolidColor(scheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch() })
                )
                if (value.isBlank()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant.copy(alpha = 0.8f)
                    )
                }
            }
            if (value.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable { onValueChange("") },
                    contentAlignment = Alignment.Center
                ) {
                    AppIcon(
                        kind = AppIconKind.Close,
                        size = 14.dp,
                        tint = scheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** 小标签（#架构）：暖沙底的胶囊签，和桌面主按钮同属「圆润」的一极。 */
@Composable
fun TagPill(
    text: String,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.secondaryContainer,
    content: Color = MaterialTheme.colorScheme.onSecondaryContainer
) {
    Surface(modifier = modifier, shape = RoundedCornerShape(percent = 50), color = container) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, letterSpacing = 0.1.sp),
            color = content,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
            maxLines = 1
        )
    }
}

/** 通用徽章：用于页面类型、引用页码、lint 严重度。 */
@Composable
fun AppBadge(
    text: String,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.primaryContainer,
    content: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    style: TextStyle = MaterialTheme.typography.labelSmall
) {
    Surface(modifier = modifier, shape = RoundedCornerShape(6.dp), color = container) {
        Text(
            text = text,
            style = style,
            color = content,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            maxLines = 1
        )
    }
}

/** 分区标题：左侧 3dp 主色短竖条做锚点，计数收成小胶囊，右侧可选操作。 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    count: Int? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(Border.accent)
                .height(14.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(scheme.primary)
        )
        Spacer(modifier = Modifier.width(Spacing.sm))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = scheme.onSurface
        )
        if (count != null) {
            Spacer(modifier = Modifier.width(Spacing.sm))
            Surface(shape = CircleShape, color = scheme.surfaceContainerHigh) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = scheme.primary,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { onAction() }
                    .padding(horizontal = Spacing.sm, vertical = Spacing.xs)
            )
        }
    }
}

/** 空态：圆角图标砖 + 标题 + 说明 + 一条快捷键提示（放在浅底 chip 里）。 */
@Composable
fun EmptyState(
    icon: AppIconKind,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    hint: String? = null
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.xl, horizontal = Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(scheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            AppIcon(
                kind = icon,
                size = 25.dp,
                tint = scheme.primary
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
            color = scheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 21.sp),
            color = scheme.onSurfaceVariant.copy(alpha = 0.78f),
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 300.dp)
        )
        if (hint != null) {
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(scheme.surfaceContainerHigh)
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    text = hint,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = scheme.onSurfaceVariant.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/** 顶部栏的图标按钮（带文字时同时显示文字）。 */
@Composable
fun IconAction(
    kind: AppIconKind,
    label: String? = null,
    onClick: () -> Unit,
    tint: Color = MaterialTheme.colorScheme.primary,
    container: Color = Color.Transparent
) {
    val iconTint by animateColorAsState(
        targetValue = tint,
        label = "iconActionTint"
    )
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(container)
            .clickable(onClick = onClick)
            .padding(horizontal = if (label == null) Spacing.sm else 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        AppIcon(kind = kind, size = 18.dp, tint = iconTint)
        if (label != null) {
            Text(text = label, style = MaterialTheme.typography.labelLarge, color = iconTint)
        }
    }
}

/** 圆形图标按钮（危险/普通两态），用于卡片内的删除等操作。 */
@Composable
fun RoundIconAction(
    kind: AppIconKind,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    size: Dp = 34.dp
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        AppIcon(kind = kind, size = 16.dp, tint = tint)
    }
}

/** 卡片内的一行「键 - 值」。 */
@Composable
fun InfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = Spacing.md)
        )
    }
}

/** 1px 分隔线（颜色比 M3 默认更淡）。 */
@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(Border.hairline)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    )
}

/** 数字 + 单位的小字，用于统计行。 */
@Composable
fun MetricText(value: String, label: String, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.Bottom) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp),
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = " $label",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 2.dp)
        )
    }
}

/**
 * 话题胶囊：选中态实心主色，未选中态浅底。
 * 用于笔记列表的话题筛选、编辑器的话题选择与百科页的话题归属。
 */
@Composable
fun TopicChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(
        targetValue = if (selected) scheme.primary else scheme.surfaceContainerHigh,
        animationSpec = tween(Motion.Fast, easing = Motion.Ease),
        label = "topicChipContainer"
    )
    val content by animateColorAsState(
        targetValue = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
        animationSpec = tween(Motion.Fast, easing = Motion.Ease),
        label = "topicChipContent"
    )
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = RoundedCornerShape(50),
        color = container,
        contentColor = content,
        modifier = modifier.pressScale(interaction)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
        ) {
            leading?.invoke()
            Text(text = text, style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1)
        }
    }
}

/** 横向可滚动的胶囊行；内容由调用方给出，避免组件知道业务结构。 */
@Composable
fun ChipRow(
    modifier: Modifier = Modifier,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit
) {
    androidx.compose.foundation.lazy.LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        content()
    }
}

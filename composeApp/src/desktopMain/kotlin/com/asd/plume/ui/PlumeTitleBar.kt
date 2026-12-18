package com.asd.plume.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import com.asd.plume.ui.components.BrandMark
import com.asd.plume.ui.theme.PlumeTheme
import java.awt.MouseInfo
import java.awt.Point

/** 自绘标题栏的高度；与 DesktopSettings 的独立工具栏无关，只属于窗口最上面这一条。 */
internal val TitleBarHeight = 40.dp

/**
 * 自绘标题栏（含菜单行）的配色。
 *
 * v4 曾把顶栏固定成墨色；v5 起跟随主题：浅色与侧栏、窗口背景同为暖沙（`background`），
 * 菜单文字落在 `onSurfaceVariant`，只用一条发丝线和内容区分开；深色主题沿用暗色顶边。
 */
internal data class ChromePalette(
    val background: Color,
    val divider: Color,
    val text: Color,
    val muted: Color,
    val faint: Color,
    val hairline: Color,
    val hover: Color,
    val pressed: Color,
    val closeHover: Color = Color(0xFFC4423C),
    val closePressed: Color = Color(0xFFA8362F)
)

private val darkChromePalette = ChromePalette(
    background = Color(0xFF171614),
    divider = Color(0x12FFFFFF),
    text = Color(0xFFF0EBE1),
    muted = Color(0xFFB6AEA0),
    faint = Color(0xFF8E877A),
    hairline = Color(0x1FFFFFFF),
    hover = Color(0x12FFFFFF),
    pressed = Color(0x1FFFFFFF)
)

private val LocalChromePalette = compositionLocalOf { darkChromePalette }

/** 浅色取 MaterialTheme 的暖纸色阶；深色返回上面那套固定暗色。须在 PlumeTheme 内调用。 */
@Composable
private fun chromePalette(): ChromePalette {
    val scheme = MaterialTheme.colorScheme
    if (scheme.background.luminance() < 0.25f) return darkChromePalette
    return ChromePalette(
        background = scheme.background,
        divider = scheme.outlineVariant.copy(alpha = 0.7f),
        text = scheme.onSurface,
        muted = scheme.onSurfaceVariant,
        faint = scheme.onSurfaceVariant.copy(alpha = 0.62f),
        hairline = scheme.outlineVariant.copy(alpha = 0.8f),
        hover = scheme.onSurface.copy(alpha = 0.055f),
        pressed = scheme.onSurface.copy(alpha = 0.09f)
    )
}

/**
 * 标题栏菜单里的一项（v7 起对齐 VS Code 的菜单项模型）。
 *
 * - [shortcut] 只是展示，真正的快捷键由窗口级 key 处理兜底；
 * - [checked] 非 null 时左侧保留对勾列（true 画出 ✓），用来表示「信息栏」这类开关项；
 * - [enabled] 为 false 时置灰且不响应悬停与点击。
 */
internal data class ChromeMenuItem(
    val label: String,
    val shortcut: String? = null,
    val danger: Boolean = false,
    val checked: Boolean? = null,
    val enabled: Boolean = true,
    val onClick: () -> Unit
)

/** 一个下拉菜单；[items] 里的 null 表示一条分隔线。 */
internal data class ChromeMenu(
    val label: String,
    val items: List<ChromeMenuItem?>
)

/**
 * 无边框窗口的自绘顶栏：品牌标 + 四个菜单 + 可拖拽空白区 + 最小化 / 最大化 / 关闭。
 *
 * - 左侧品牌区与右侧空白区都能拖动窗口；双击在「最大化 / 还原」间切换；
 * - 下拉菜单用应用自己的纸色与圆角，不依赖系统菜单条；
 * - 关闭走调用方传入的 [onClose]（主窗口仍是「问 / 最小化 / 退出」三态策略）。
 */
@Composable
internal fun PlumeTitleBar(
    windowState: WindowState,
    window: java.awt.Window,
    darkTheme: Boolean,
    menus: List<ChromeMenu>,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    // 注意：PlumeTheme 内部是一个 fillMaxSize 的 Surface，必须先由外层 Box 钉死 40dp 高度，
    // 否则在 Column 里它会吃掉整扇窗口的高度（无权重子项拿到的是「剩余最大高度」）。
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(TitleBarHeight)
    ) {
        PlumeTheme(darkTheme = darkTheme) {
            val chrome = chromePalette()
            CompositionLocalProvider(LocalChromePalette provides chrome) {
            var openMenu by remember { mutableStateOf<String?>(null) }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(chrome.background)
            ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 品牌区：v6 起只留图标（品牌字标已从侧栏/顶栏撤下），可拖拽、可双击。
                Row(
                    modifier = Modifier
                        .fillMaxHeight()
                        .chromeDrag(window, windowState)
                        .padding(start = 14.dp, end = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BrandMark(size = 20.dp, iconSize = 11.dp)
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(14.dp)
                        .background(chrome.hairline)
                )
                Spacer(modifier = Modifier.width(8.dp))

                menus.forEach { menu ->
                    ChromeMenuButton(
                        menu = menu,
                        open = openMenu == menu.label,
                        anyOpen = openMenu != null,
                        onOpen = { openMenu = menu.label },
                        onClose = { if (openMenu == menu.label) openMenu = null }
                    )
                }

                // 空白区：同样可拖拽 / 双击。
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .chromeDrag(window, windowState)
                )

                ChromeWindowButton(ChromeGlyph.Minimize) { windowState.isMinimized = true }
                ChromeWindowButton(
                    kind = if (windowState.placement == WindowPlacement.Maximized) ChromeGlyph.Restore else ChromeGlyph.Maximize
                ) {
                    windowState.placement =
                        if (windowState.placement == WindowPlacement.Maximized) WindowPlacement.Floating
                        else WindowPlacement.Maximized
                }
                ChromeWindowButton(ChromeGlyph.Close, danger = true, onClick = onClose)
            }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(chrome.divider)
                )
            }
            }
        }
    }
}

/**
 * 拖动移动窗口；双击最大化 / 还原。最大化时起拖会先还原，再跟随鼠标移动。
 *
 * 位置用「按下时的窗口位置 + 指针在屏幕上的总位移」算，而不是把每帧的 dragAmount 累加到 window.location：
 * 窗口跟着指针移动后，指针在窗口内的相对坐标会被反向改写，按增量累加会来回过冲（表现为拖动时窗口抖动）。
 * 屏幕绝对坐标不受窗口自身移动影响，因此不会形成反馈回路。
 */
private fun Modifier.chromeDrag(window: java.awt.Window, state: WindowState): Modifier = this
    .pointerInput(window, state) {
        var anchorPointer: Point? = null
        var anchorWindow: Point? = null
        detectDragGestures(
            onDragStart = {
                anchorPointer = MouseInfo.getPointerInfo()?.location
                anchorWindow = null
            },
            onDragEnd = { anchorPointer = null; anchorWindow = null },
            onDragCancel = { anchorPointer = null; anchorWindow = null },
            onDrag = { change, _ ->
                change.consume()
                if (state.placement == WindowPlacement.Maximized) {
                    state.placement = WindowPlacement.Floating
                    // 还原后的窗口位置由系统异步写回：下一帧再取锚点，避免用最大化时的坐标起算。
                    anchorWindow = null
                    anchorPointer = MouseInfo.getPointerInfo()?.location
                    return@detectDragGestures
                }
                val pointer = MouseInfo.getPointerInfo()?.location ?: return@detectDragGestures
                if (anchorWindow == null) {
                    anchorWindow = window.location
                    anchorPointer = pointer
                }
                val from = anchorPointer ?: return@detectDragGestures
                val base = anchorWindow ?: return@detectDragGestures
                val target = Point(
                    base.x + pointer.x - from.x,
                    base.y + pointer.y - from.y
                )
                if (window.location != target) window.location = target
            }
        )
    }
    .pointerInput(window, state) {
        detectTapGestures(
            onDoubleTap = {
                state.placement =
                    if (state.placement == WindowPlacement.Maximized) WindowPlacement.Floating
                    else WindowPlacement.Maximized
            }
        )
    }

@Composable
private fun ChromeMenuButton(
    menu: ChromeMenu,
    open: Boolean,
    anyOpen: Boolean,
    onOpen: () -> Unit,
    onClose: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val chrome = LocalChromePalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val highlighted = open || hovered || pressed
    // VS Code 的行为：已经有菜单展开时，鼠标滑到相邻菜单直接切换，不必先点掉旧的。
    if (hovered && anyOpen && !open) {
        androidx.compose.runtime.LaunchedEffect(Unit) { onOpen() }
    }
    Box {
        Box(
            modifier = Modifier
                .height(24.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(
                    when {
                        open -> chrome.pressed
                        highlighted -> chrome.hover
                        else -> Color.Transparent
                    }
                )
                .hoverable(interaction)
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = { if (open) onClose() else onOpen() }
                )
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = menu.label,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.8.sp
                ),
                color = if (highlighted) chrome.text else chrome.muted
            )
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = onClose,
            modifier = Modifier.width(288.dp),
            offset = DpOffset(0.dp, 2.dp),
            shape = RoundedCornerShape(6.dp),
            containerColor = scheme.surface,
            tonalElevation = 0.dp,
            shadowElevation = 18.dp,
            border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.85f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 5.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                menu.items.forEach { item ->
                    if (item == null) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            color = scheme.outlineVariant.copy(alpha = 0.75f)
                        )
                    } else {
                        ChromeMenuRow(item = item, onDismiss = onClose)
                    }
                }
            }
        }
    }
}

@Composable
private fun ChromeMenuRow(item: ChromeMenuItem, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    // VS Code 式高亮：悬停整行铺主色底，文字与快捷键一起反白。
    val active = item.enabled && (hovered || pressed)
    val foreground = when {
        !item.enabled -> scheme.onSurface.copy(alpha = 0.36f)
        item.danger -> scheme.error
        active -> scheme.onPrimary
        else -> scheme.onSurface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (active) scheme.primary else Color.Transparent)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(
                enabled = item.enabled,
                interactionSource = interaction,
                indication = null
            ) {
                if (item.enabled) {
                    onDismiss()
                    item.onClick()
                }
            }
            .padding(start = 6.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.width(24.dp).height(18.dp), contentAlignment = Alignment.Center) {
            if (item.checked == true) CheckGlyph(color = foreground)
        }
        Text(
            text = item.label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
            color = foreground
        )
        if (item.shortcut != null) {
            Spacer(modifier = Modifier.width(20.dp))
            Text(
                text = item.shortcut,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.5.sp,
                    letterSpacing = 0.4.sp
                ),
                color = when {
                    active -> scheme.onPrimary.copy(alpha = 0.80f)
                    else -> (if (item.danger) scheme.error else scheme.onSurfaceVariant).copy(alpha = 0.68f)
                }
            )
        }
    }
}

/** 菜单项左侧的对勾：两段线，圆头圆角，和 VS Code 的 ✓ 外形一致。 */
@Composable
private fun CheckGlyph(color: Color) {
    Canvas(modifier = Modifier.size(12.dp)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.14f, h * 0.54f)
            lineTo(w * 0.40f, h * 0.78f)
            lineTo(w * 0.87f, h * 0.24f)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

private enum class ChromeGlyph { Minimize, Maximize, Restore, Close }

@Composable
private fun ChromeWindowButton(
    kind: ChromeGlyph,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    val chrome = LocalChromePalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val background = when {
        danger && pressed -> chrome.closePressed
        danger && hovered -> chrome.closeHover
        pressed -> chrome.pressed
        hovered -> chrome.hover
        else -> Color.Transparent
    }
    val tint = when {
        danger && hovered -> Color.White
        hovered -> chrome.text
        else -> chrome.muted
    }
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .width(46.dp)
            .background(background)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Default)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(14.dp)) {
            val w = size.width
            val h = size.height
            val strokeWidth = 1.1.dp.toPx()
            val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
            when (kind) {
                ChromeGlyph.Minimize -> drawLine(
                    color = tint,
                    start = Offset(w * 0.5f - 4.2.dp.toPx(), h * 0.5f),
                    end = Offset(w * 0.5f + 4.2.dp.toPx(), h * 0.5f),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round
                )

                ChromeGlyph.Close -> {
                    val a = 3.6.dp.toPx()
                    drawLine(tint, Offset(a, a), Offset(w - a, h - a), strokeWidth, StrokeCap.Round)
                    drawLine(tint, Offset(w - a, a), Offset(a, h - a), strokeWidth, StrokeCap.Round)
                }

                ChromeGlyph.Maximize -> drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.2f, h * 0.2f),
                    size = Size(w * 0.6f, h * 0.6f),
                    cornerRadius = CornerRadius(1.8.dp.toPx()),
                    style = stroke
                )

                ChromeGlyph.Restore -> {
                    // 后面的小方框：只画露出来的上边与右边
                    val offset = 1.9.dp.toPx()
                    val side = w * 0.5f
                    val backLeft = w * 0.3f + offset
                    val backTop = h * 0.14f
                    drawRoundRect(
                        color = tint,
                        topLeft = Offset(backLeft, backTop),
                        size = Size(side, side),
                        cornerRadius = CornerRadius(1.4.dp.toPx()),
                        style = stroke
                    )
                    drawRoundRect(
                        color = chrome.background,
                        topLeft = Offset(backLeft - 2.dp.toPx(), backTop + 2.dp.toPx()),
                        size = Size(side, side - 2.dp.toPx())
                    )
                    drawRoundRect(
                        color = tint,
                        topLeft = Offset(w * 0.16f, h * 0.34f),
                        size = Size(side, side),
                        cornerRadius = CornerRadius(1.4.dp.toPx()),
                        style = stroke
                    )
                }
            }
        }
    }
}

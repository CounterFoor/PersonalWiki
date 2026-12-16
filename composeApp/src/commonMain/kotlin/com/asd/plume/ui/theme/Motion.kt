package com.asd.plume.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer

/**
 * 是否「减少动态效果」。由 `App` 根据系统无障碍开关与应用内偏好算出后提供。
 *
 * 为 true 时：整页转场与编辑 / 预览切换直接切换、品牌头图静止、按压缩放关闭。
 * 颜色渐变（几十毫秒级的状态反馈）保留——它不产生位移，也是「点到了」的唯一视觉确认。
 */
val LocalReducedMotion = staticCompositionLocalOf { false }

/**
 * 动效令牌。
 *
 * 所有动画的时长与缓动都从这里取，屏幕里不再各写一个 `tween(200)`：
 * - 状态反馈（悬停、选中、聚焦）用 [Fast]；
 * - 元素进出、位置变化用 [Standard]；
 * - 整页转场用 [Emphasized]；
 * - 进入用减速曲线（先快后慢，像「落定」），退出用加速曲线（先慢后快，像「离开」）。
 *
 * 规范与取值理由见 `docs/features/ui-polish.md`。
 */
object Motion {
    /** 悬停 / 选中 / 聚焦等状态反馈。 */
    const val Fast = 140

    /** 元素进出与位置变化。 */
    const val Standard = 220

    /** 整页转场。 */
    const val Emphasized = 320

    /** 通用缓动：对称，用于颜色与尺寸变化。 */
    val Ease = FastOutSlowInEasing

    /** 进入：先快后慢。 */
    val Decelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    /** 退出：先慢后快。 */
    val Accelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    /** 卡片 / 按钮按下时的缩放比例：2.5% 的下沉足够有手感，又不会让文字发虚。 */
    const val PressedScale = 0.975f
}

/**
 * 可点卡片的标准写法：按下下沉回弹 + 按形状裁切 + 点击。
 *
 * 等价于手写「同一个 interactionSource 同时交给 [pressScale] 与 `clickable`」，
 * 并保证缩放在 `clip` 之前（描边随卡片一起缩放）。手机 / 鸿蒙的列表卡片统一用它，
 * 桌面行不用（桌面有悬停与按压底色，再缩放会让密集列表抖动）。
 */
fun Modifier.pressableClick(
    shape: Shape,
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    pressScale(interaction)
        .clip(shape)
        .clickable(
            interactionSource = interaction,
            indication = LocalIndication.current,
            enabled = enabled,
            onClick = onClick
        )
}

/**
 * 按压下沉：按下时轻微缩小，松开时用弹簧回弹。
 *
 * 只负责缩放，不负责点击：调用方把同一个 [interactionSource] 传给自己的 `clickable`，
 * 这样涟漪、点击与缩放读的是同一份按压状态。
 * 放在 `clip` / `clickable` 之前，整张卡片（含描边）一起缩放。
 */
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = Motion.PressedScale
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val reduced = LocalReducedMotion.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduced) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "pressScale"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

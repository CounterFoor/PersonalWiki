package com.asd.plume.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import com.asd.plume.ui.theme.IconSize

/**
 * 线性图标集合。
 *
 * 为什么不引入图标库：`org.jetbrains.compose.material:material-icons-extended`
 * 在 CMP 1.12.2 上不存在（Maven 404），而 core 图标只有几十个常用项、风格也不统一。
 * 这里用 Canvas 自绘一套 24×24 网格的描边图标，跨平台一致、零依赖、体积几乎为零。
 */
enum class AppIconKind {
    Notes,
    Wiki,
    Settings,
    Search,
    Plus,
    Graph,
    Lint,
    Back,
    Forward,
    Tag,
    Trash,
    Close,
    Sparkle,
    Source,
    Clock,
    Share,
    Account,
    Info,
    Plume,
    Expand
}

@Composable
fun AppIcon(
    kind: AppIconKind,
    modifier: Modifier = Modifier,
    size: Dp = IconSize.md,
    tint: Color = LocalContentColor.current
) {
    Canvas(modifier = modifier.size(size)) {
        val stroke = Stroke(
            width = this.size.minDimension * 0.085f,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
        when (kind) {
            AppIconKind.Notes -> drawNotes(tint, stroke)
            AppIconKind.Wiki -> drawWiki(tint, stroke)
            AppIconKind.Settings -> drawSettings(tint, stroke)
            AppIconKind.Search -> drawSearch(tint, stroke)
            AppIconKind.Plus -> drawPlus(tint, stroke)
            AppIconKind.Graph -> drawGraph(tint, stroke)
            AppIconKind.Lint -> drawLint(tint, stroke)
            AppIconKind.Back -> drawChevron(tint, stroke, pointsLeft = true)
            AppIconKind.Forward -> drawChevron(tint, stroke, pointsLeft = false)
            AppIconKind.Tag -> drawTag(tint, stroke)
            AppIconKind.Trash -> drawTrash(tint, stroke)
            AppIconKind.Close -> drawClose(tint, stroke)
            AppIconKind.Sparkle -> drawSparkle(tint, stroke)
            AppIconKind.Source -> drawSource(tint, stroke)
            AppIconKind.Clock -> drawClock(tint, stroke)
            AppIconKind.Share -> drawShare(tint, stroke)
            AppIconKind.Account -> drawAccount(tint, stroke)
            AppIconKind.Info -> drawInfo(tint, stroke)
            AppIconKind.Plume -> drawPlume(tint, stroke)
            AppIconKind.Expand -> drawExpand(tint, stroke)
        }
    }
}

/** 全屏：四个向外的直角括号。 */
private fun DrawScope.drawExpand(tint: Color, stroke: Stroke) {
    val path = Path().apply {
        // 左上
        moveTo(size.width * 0.17f, size.height * 0.38f)
        lineTo(size.width * 0.17f, size.height * 0.17f)
        lineTo(size.width * 0.38f, size.height * 0.17f)
        // 右上
        moveTo(size.width * 0.62f, size.height * 0.17f)
        lineTo(size.width * 0.83f, size.height * 0.17f)
        lineTo(size.width * 0.83f, size.height * 0.38f)
        // 右下
        moveTo(size.width * 0.83f, size.height * 0.62f)
        lineTo(size.width * 0.83f, size.height * 0.83f)
        lineTo(size.width * 0.62f, size.height * 0.83f)
        // 左下
        moveTo(size.width * 0.38f, size.height * 0.83f)
        lineTo(size.width * 0.17f, size.height * 0.83f)
        lineTo(size.width * 0.17f, size.height * 0.62f)
    }
    drawPath(path, tint, style = stroke)
}

/**
 * 纸飞机（品牌标）：与图标里的折纸飞机同向（朝右上），左翼尖 → 右上尖 → 下翼尖 → 内折点，
 * 再用一条中缝把内折点连到右上尖。
 */
private fun DrawScope.drawPlume(tint: Color, stroke: Stroke) {
    val plane = Path().apply {
        moveTo(size.width * 0.14f, size.height * 0.50f)
        lineTo(size.width * 0.86f, size.height * 0.16f)
        lineTo(size.width * 0.60f, size.height * 0.84f)
        lineTo(size.width * 0.46f, size.height * 0.58f)
        close()
    }
    drawPath(plane, tint, style = stroke)
    drawLine(tint, at(0.46f, 0.58f), at(0.86f, 0.16f), strokeWidth = stroke.width, cap = StrokeCap.Round)
}

/** 归一化坐标 → 画布坐标。 */
private fun DrawScope.at(x: Float, y: Float) = Offset(size.width * x, size.height * y)

private fun DrawScope.drawNotes(tint: Color, stroke: Stroke) {
    drawRoundRect(
        color = tint,
        topLeft = at(0.16f, 0.10f),
        size = Size(size.width * 0.68f, size.height * 0.80f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.width * 0.14f),
        style = stroke
    )
    listOf(0.32f, 0.48f, 0.64f).forEachIndexed { index, y ->
        drawLine(
            color = tint,
            start = at(0.30f, y),
            end = at(if (index == 2) 0.58f else 0.70f, y),
            strokeWidth = stroke.width,
            cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.drawWiki(tint: Color, stroke: Stroke) {
    // 打开的书：两页 + 中缝
    val left = Path().apply {
        moveTo(size.width * 0.12f, size.height * 0.24f)
        quadraticTo(size.width * 0.30f, size.height * 0.16f, size.width * 0.50f, size.height * 0.26f)
        lineTo(size.width * 0.50f, size.height * 0.84f)
        quadraticTo(size.width * 0.30f, size.height * 0.74f, size.width * 0.12f, size.height * 0.82f)
        close()
    }
    val right = Path().apply {
        moveTo(size.width * 0.88f, size.height * 0.24f)
        quadraticTo(size.width * 0.70f, size.height * 0.16f, size.width * 0.50f, size.height * 0.26f)
        lineTo(size.width * 0.50f, size.height * 0.84f)
        quadraticTo(size.width * 0.70f, size.height * 0.74f, size.width * 0.88f, size.height * 0.82f)
        close()
    }
    drawPath(left, tint, style = stroke)
    drawPath(right, tint, style = stroke)
}

private fun DrawScope.drawSettings(tint: Color, stroke: Stroke) {
    val center = at(0.5f, 0.5f)
    val outer = size.minDimension * 0.34f
    val inner = size.minDimension * 0.13f
    drawCircle(tint, radius = outer, center = center, style = stroke)
    drawCircle(tint, radius = inner, center = center, style = stroke)
    repeat(8) { index ->
        val angle = (index * 45f) * (PI / 180f).toFloat()
        val from = Offset(
            center.x + outer * 1.02f * cos(angle),
            center.y + outer * 1.02f * sin(angle)
        )
        val to = Offset(
            center.x + outer * 1.24f * cos(angle),
            center.y + outer * 1.24f * sin(angle)
        )
        drawLine(tint, from, to, strokeWidth = stroke.width, cap = StrokeCap.Round)
    }
}

private fun DrawScope.drawSearch(tint: Color, stroke: Stroke) {
    drawCircle(tint, radius = size.minDimension * 0.26f, center = at(0.42f, 0.42f), style = stroke)
    drawLine(tint, at(0.62f, 0.62f), at(0.86f, 0.86f), strokeWidth = stroke.width, cap = StrokeCap.Round)
}

private fun DrawScope.drawPlus(tint: Color, stroke: Stroke) {
    drawLine(tint, at(0.5f, 0.18f), at(0.5f, 0.82f), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(tint, at(0.18f, 0.5f), at(0.82f, 0.5f), strokeWidth = stroke.width, cap = StrokeCap.Round)
}

private fun DrawScope.drawGraph(tint: Color, stroke: Stroke) {
    val a = at(0.24f, 0.72f)
    val b = at(0.52f, 0.26f)
    val c = at(0.80f, 0.64f)
    val r = size.minDimension * 0.10f
    drawLine(tint, a, b, strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(tint, b, c, strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(tint, a, c, strokeWidth = stroke.width, cap = StrokeCap.Round)
    listOf(a, b, c).forEach { drawCircle(tint, radius = r, center = it) }
}

private fun DrawScope.drawLint(tint: Color, stroke: Stroke) {
    drawCircle(tint, radius = size.minDimension * 0.36f, center = at(0.5f, 0.5f), style = stroke)
    val check = Path().apply {
        moveTo(size.width * 0.33f, size.height * 0.52f)
        lineTo(size.width * 0.45f, size.height * 0.65f)
        lineTo(size.width * 0.68f, size.height * 0.37f)
    }
    drawPath(check, tint, style = stroke)
}

private fun DrawScope.drawChevron(tint: Color, stroke: Stroke, pointsLeft: Boolean) {
    val x1 = if (pointsLeft) 0.60f else 0.40f
    val x2 = if (pointsLeft) 0.36f else 0.64f
    val path = Path().apply {
        moveTo(size.width * x1, size.height * 0.20f)
        lineTo(size.width * x2, size.height * 0.50f)
        lineTo(size.width * x1, size.height * 0.80f)
    }
    drawPath(path, tint, style = stroke)
}

private fun DrawScope.drawTag(tint: Color, stroke: Stroke) {
    val path = Path().apply {
        moveTo(size.width * 0.20f, size.height * 0.20f)
        lineTo(size.width * 0.58f, size.height * 0.20f)
        lineTo(size.width * 0.82f, size.height * 0.46f)
        lineTo(size.width * 0.46f, size.height * 0.82f)
        lineTo(size.width * 0.20f, size.height * 0.56f)
        close()
    }
    drawPath(path, tint, style = stroke)
    drawCircle(tint, radius = size.minDimension * 0.05f, center = at(0.36f, 0.36f))
}

private fun DrawScope.drawTrash(tint: Color, stroke: Stroke) {
    drawLine(tint, at(0.16f, 0.26f), at(0.84f, 0.26f), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(tint, at(0.40f, 0.26f), at(0.40f, 0.16f), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(tint, at(0.60f, 0.26f), at(0.60f, 0.16f), strokeWidth = stroke.width, cap = StrokeCap.Round)
    val body = Path().apply {
        moveTo(size.width * 0.26f, size.height * 0.26f)
        lineTo(size.width * 0.32f, size.height * 0.84f)
        lineTo(size.width * 0.68f, size.height * 0.84f)
        lineTo(size.width * 0.74f, size.height * 0.26f)
    }
    drawPath(body, tint, style = stroke)
    drawLine(tint, at(0.44f, 0.40f), at(0.44f, 0.70f), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(tint, at(0.56f, 0.40f), at(0.56f, 0.70f), strokeWidth = stroke.width, cap = StrokeCap.Round)
}

private fun DrawScope.drawClose(tint: Color, stroke: Stroke) {
    drawLine(tint, at(0.26f, 0.26f), at(0.74f, 0.74f), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(tint, at(0.74f, 0.26f), at(0.26f, 0.74f), strokeWidth = stroke.width, cap = StrokeCap.Round)
}

private fun DrawScope.drawSparkle(tint: Color, stroke: Stroke) {
    val path = Path().apply {
        moveTo(size.width * 0.50f, size.height * 0.10f)
        quadraticTo(size.width * 0.56f, size.height * 0.44f, size.width * 0.90f, size.height * 0.50f)
        quadraticTo(size.width * 0.56f, size.height * 0.56f, size.width * 0.50f, size.height * 0.90f)
        quadraticTo(size.width * 0.44f, size.height * 0.56f, size.width * 0.10f, size.height * 0.50f)
        quadraticTo(size.width * 0.44f, size.height * 0.44f, size.width * 0.50f, size.height * 0.10f)
        close()
    }
    drawPath(path, tint, style = stroke)
}

private fun DrawScope.drawSource(tint: Color, stroke: Stroke) {
    val doc = Path().apply {
        moveTo(size.width * 0.22f, size.height * 0.12f)
        lineTo(size.width * 0.60f, size.height * 0.12f)
        lineTo(size.width * 0.80f, size.height * 0.34f)
        lineTo(size.width * 0.80f, size.height * 0.88f)
        lineTo(size.width * 0.22f, size.height * 0.88f)
        close()
    }
    drawPath(doc, tint, style = stroke)
    drawLine(tint, at(0.60f, 0.12f), at(0.60f, 0.34f), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(tint, at(0.60f, 0.34f), at(0.80f, 0.34f), strokeWidth = stroke.width, cap = StrokeCap.Round)
}

private fun DrawScope.drawClock(tint: Color, stroke: Stroke) {
    drawCircle(tint, radius = size.minDimension * 0.36f, center = at(0.5f, 0.5f), style = stroke)
    drawLine(tint, at(0.5f, 0.5f), at(0.5f, 0.30f), strokeWidth = stroke.width, cap = StrokeCap.Round)
    drawLine(tint, at(0.5f, 0.5f), at(0.66f, 0.60f), strokeWidth = stroke.width, cap = StrokeCap.Round)
}

/** 分享：三个节点 + 两条连线。 */
private fun DrawScope.drawShare(tint: Color, stroke: Stroke) {
    val r = size.minDimension * 0.11f
    val left = at(0.26f, 0.5f)
    val top = at(0.72f, 0.24f)
    val bottom = at(0.72f, 0.76f)
    drawLine(tint, left, top, stroke.width, stroke.cap)
    drawLine(tint, left, bottom, stroke.width, stroke.cap)
    listOf(left, top, bottom).forEach { center ->
        drawCircle(tint, radius = r, center = center, style = stroke)
    }
}

/** 账号：圆头 + 肩线。 */
private fun DrawScope.drawAccount(tint: Color, stroke: Stroke) {
    drawCircle(tint, radius = size.minDimension * 0.17f, center = at(0.5f, 0.33f), style = stroke)
    drawArc(
        color = tint,
        startAngle = 200f,
        sweepAngle = 140f,
        useCenter = false,
        topLeft = at(0.2f, 0.52f),
        size = Size(size.width * 0.6f, size.height * 0.36f),
        style = stroke
    )
}

/** 信息图标：圆圈里一个小圆点与一条竖线。 */
private fun DrawScope.drawInfo(tint: Color, stroke: Stroke) {
    drawCircle(
        color = tint,
        radius = size.minDimension * 0.36f,
        center = center,
        style = stroke
    )
    drawCircle(
        color = tint,
        radius = size.minDimension * 0.055f,
        center = at(0.5f, 0.34f)
    )
    drawLine(
        color = tint,
        start = at(0.5f, 0.47f),
        end = at(0.5f, 0.68f),
        strokeWidth = stroke.width,
        cap = androidx.compose.ui.graphics.StrokeCap.Round
    )
}

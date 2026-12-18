package com.asd.plume.ui.wiki

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asd.plume.wiki.PageKind
import com.asd.plume.wiki.ReferenceType
import com.asd.plume.wiki.SourceKind
import com.asd.plume.wiki.WikiGraph
import com.asd.plume.wiki.WikiNode
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 引用图谱顶部的「小型 3D 知识网络」。
 *
 * 与「3D 知识网络」的立方体壳点不同，这里用 Fibonacci 球面摊开整张图（页面 + 源文件）：
 * 拖拽绕 Y/X 轴旋转，指针悬停高亮，点击选中并交给外层显示节点详情。
 * 渲染是一条极简 3D 管线：球面坐标 → 旋转 → 透视投影 → 按深度排序 → Canvas 绘制。
 *
 * 画布固定用深靛蓝「星图」底色，不随纸面主题翻转：它是一块看图用的暗房，
 * 节点用分类色区分页面类型，源文件用暖金沙色。
 */
internal object NetworkColors {
    val page = Color(0xFF8E9BFF)
    val source = Color(0xFFE8B86A)
    val label = Color(0xFFE9ECFF)
    val citation = Color(0xFFC3CCFF)
    val link = Color(0xFF7C89FF)
    val backdropTop = Color(0xFF1A1F63)
    val backdropBottom = Color(0xFF070914)
}

internal fun networkNodeColor(node: WikiNode): Color {
    if (node.sourceKind == SourceKind.Source) return NetworkColors.source
    return when (node.pageKind) {
        PageKind.Entity -> Color(0xFF5AA2FF)
        PageKind.Comparison -> Color(0xFFC0A2FF)
        PageKind.Plan -> Color(0xFF7ED9C4)
        PageKind.Concept -> Color(0xFF8E9BFF)
        PageKind.Overview -> Color(0xFFF2C77E)
        PageKind.Other, null -> Color(0xFF9AA3BF)
    }
}

private data class NetVec3(val x: Float, val y: Float, val z: Float)

private data class ProjectedNetNode(
    val node: WikiNode,
    val center: Offset,
    val depth: Float,
    val scale: Float,
    val radius: Float
)

@Composable
internal fun WikiNetwork3D(
    graph: WikiGraph,
    modifier: Modifier = Modifier,
    selectedId: String? = null,
    onSelect: (WikiNode?) -> Unit = {},
    fullscreen: Boolean = false
) {
    val nodes = graph.nodes
    val positions = remember(nodes) { spherePositions(nodes.size) }
    var yaw by remember { mutableFloatStateOf(0.62f) }
    var pitch by remember { mutableFloatStateOf(-0.26f) }
    var dragging by remember { mutableStateOf(false) }
    var hoveredId by remember { mutableStateOf<String?>(null) }

    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(
        fontSize = if (fullscreen) 13.sp else 11.sp,
        lineHeight = if (fullscreen) 18.sp else 15.sp,
        fontWeight = FontWeight.Medium,
        color = NetworkColors.label
    )
    val strongStyle = labelStyle.copy(fontWeight = FontWeight.SemiBold, color = Color.White)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(if (fullscreen) 0.dp else 14.dp))
            .background(
                Brush.radialGradient(
                    colors = listOf(NetworkColors.backdropTop, NetworkColors.backdropBottom),
                    radius = if (fullscreen) 1700f else 720f
                )
            )
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val canvasW = constraints.maxWidth.toFloat()
            val canvasH = constraints.maxHeight.toFloat()
            val center = Offset(canvasW / 2f, canvasH / 2f)
            val sphereRadius = minOf(canvasW, canvasH) * if (fullscreen) 0.31f else 0.30f
            val maxDegree = remember(graph) {
                nodes.maxOfOrNull { node ->
                    graph.edges.count { it.sourceId == node.id || it.targetId == node.id }
                }?.coerceAtLeast(1) ?: 1
            }

            val projected = remember(yaw, pitch, graph, canvasW, canvasH, fullscreen) {
                positions.mapIndexed { index, point ->
                    val rotated = netRotate(point, yaw, pitch)
                    val scale = netPerspective(rotated.z)
                    val node = nodes[index]
                    val degree = graph.edges.count { it.sourceId == node.id || it.targetId == node.id }
                    val base = if (fullscreen) 8.5f else 5.5f
                    val grow = (degree.toFloat() / maxDegree) * (if (fullscreen) 6.5f else 4.2f)
                    ProjectedNetNode(
                        node = node,
                        center = Offset(
                            center.x + rotated.x * sphereRadius * scale,
                            center.y + rotated.y * sphereRadius * scale
                        ),
                        depth = rotated.z,
                        scale = scale,
                        radius = (base + grow) * (scale * 0.72f + 0.28f)
                    )
                }
            }
            val latestProjected = rememberUpdatedState(projected)

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(graph) {
                        detectDragGestures(
                            onDragStart = { dragging = true; hoveredId = null },
                            onDragEnd = { dragging = false },
                            onDragCancel = { dragging = false }
                        ) { change, drag ->
                            change.consume()
                            yaw += drag.x * 0.0075f
                            pitch = (pitch + drag.y * 0.006f).coerceIn(-1.15f, 1.15f)
                        }
                    }
                    .pointerInput(graph) {
                        detectTapGestures { tap ->
                            val threshold = 26.dp.toPx()
                            val hit = latestProjected.value
                                .minByOrNull { (it.center - tap).getDistance() }
                            if (hit != null && (hit.center - tap).getDistance() <= threshold + hit.radius) {
                                onSelect(hit.node)
                            } else {
                                onSelect(null)
                            }
                        }
                    }
                    .pointerInput(graph) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                when (event.type) {
                                    PointerEventType.Move -> if (!dragging) {
                                        val pos = event.changes.firstOrNull()?.position
                                        if (pos != null) {
                                            val hit = latestProjected.value
                                                .minByOrNull { (it.center - pos).getDistance() }
                                            hoveredId = hit
                                                ?.takeIf { (it.center - pos).getDistance() <= 30.dp.toPx() + it.radius }
                                                ?.node?.id
                                        }
                                    }
                                    PointerEventType.Exit -> hoveredId = null
                                    else -> Unit
                                }
                            }
                        }
                    }
            ) {
                drawSphereCage(center, sphereRadius, yaw, pitch, fullscreen)

                // 1) 连线：脚注引用更亮更粗，跨页链接更细更淡；选中节点的边提亮。
                graph.edges.forEach { edge ->
                    val from = projected.firstOrNull { it.node.id == edge.sourceId } ?: return@forEach
                    val to = projected.firstOrNull { it.node.id == edge.targetId } ?: return@forEach
                    val isCitation = edge.type == ReferenceType.Citation
                    val highlighted = selectedId != null &&
                        (edge.sourceId == selectedId || edge.targetId == selectedId)
                    val avgDepth = (from.depth + to.depth) / 2f
                    val baseAlpha = if (isCitation) 0.46f - avgDepth * 0.12f else 0.30f - avgDepth * 0.08f
                    val alpha = (if (highlighted) 0.95f else baseAlpha).coerceIn(0.12f, 0.9f)
                    drawLine(
                        color = (if (isCitation) NetworkColors.citation else NetworkColors.link)
                            .copy(alpha = alpha),
                        start = from.center,
                        end = to.center,
                        strokeWidth = if (isCitation) 1.7.dp.toPx() else 1.0.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // 2) 节点光晕与球体（远→近）。
                val ordered = projected.sortedBy { it.depth }
                ordered.forEach { item ->
                    val isSelected = selectedId == item.node.id
                    val isHovered = hoveredId == item.node.id
                    val color = networkNodeColor(item.node)
                    val r = item.radius * (if (isHovered || isSelected) 1.12f else 1f)
                    if (isSelected) {
                        drawCircle(color = Color.White.copy(alpha = 0.28f), radius = r * 2.6f, center = item.center)
                        drawCircle(
                            color = Color.White.copy(alpha = 0.85f),
                            radius = r * 2.6f,
                            center = item.center,
                            style = Stroke(width = 1.4.dp.toPx())
                        )
                    }
                    drawCircle(color = color.copy(alpha = 0.18f), radius = r * 2.2f, center = item.center)
                    drawCircle(color = color, radius = r, center = item.center)
                    drawCircle(color = Color.White.copy(alpha = 0.92f), radius = r * 0.32f, center = item.center)
                }

                // 3) 名称标签：每个节点都带名字，前层更亮；选中/悬停用粗体白字 + 描边。
                val maxLabelWidth = (canvasW * if (fullscreen) 0.30f else 0.44f).toInt()
                val placedLabels = mutableListOf<Rect>()
                ordered.forEach { item ->
                    val isSelected = selectedId == item.node.id
                    val isHovered = hoveredId == item.node.id
                    val strong = isSelected || isHovered
                    val layout = measurer.measure(
                        text = item.node.title,
                        style = if (strong) strongStyle else labelStyle,
                        overflow = TextOverflow.Ellipsis,
                        maxLines = 1,
                        constraints = Constraints(maxWidth = maxLabelWidth)
                    )
                    val padH = 7.dp.toPx()
                    val padV = 3.dp.toPx()
                    val pillW = layout.size.width + padH * 2
                    val pillH = layout.size.height + padV * 2
                    val x = (item.center.x - pillW / 2f).coerceIn(4.dp.toPx(), (canvasW - pillW - 4.dp.toPx()).coerceAtLeast(4.dp.toPx()))
                    val preferredY = (item.center.y + item.radius * 2.3f + 4.dp.toPx())
                        .coerceAtMost(canvasH - pillH - 4.dp.toPx())
                    // 简单的贪心避让：与已画出的标签相撞就往下挪一行，实在放不下再用原位。
                    var y = preferredY
                    var tries = 0
                    while (tries < 8 && placedLabels.any { it.overlaps(Rect(x, y, x + pillW, y + pillH)) }) {
                        y += pillH + 2.dp.toPx()
                        tries++
                    }
                    if (y > canvasH - pillH - 4.dp.toPx()) y = preferredY
                    placedLabels += Rect(x, y, x + pillW, y + pillH)
                    val depthFade = ((item.depth + 1f) / 2f).coerceIn(0f, 1f)
                    val pillAlpha = if (strong) 0.94f else 0.56f + depthFade * 0.18f
                    drawRoundRect(
                        color = Color(0xFF060920).copy(alpha = pillAlpha),
                        topLeft = Offset(x, y),
                        size = Size(pillW, pillH),
                        cornerRadius = CornerRadius(pillH / 2f)
                    )
                    if (strong) {
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.55f),
                            topLeft = Offset(x, y),
                            size = Size(pillW, pillH),
                            cornerRadius = CornerRadius(pillH / 2f),
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                    drawText(
                        textLayoutResult = layout,
                        topLeft = Offset(x + padH, y + padV)
                    )
                }
            }
        }
    }
}

/** 透视：z 越大越远、越小。 */
private fun netPerspective(z: Float): Float = 1.35f - z * 0.32f

private fun netProject(p: NetVec3, center: Offset, radius: Float): Offset {
    val scale = netPerspective(p.z)
    return Offset(center.x + p.x * radius * scale, center.y + p.y * radius * scale)
}

private fun netRotate(p: NetVec3, yaw: Float, pitch: Float): NetVec3 {
    val cy = cos(yaw)
    val sy = sin(yaw)
    val x1 = p.x * cy - p.z * sy
    val z1 = p.x * sy + p.z * cy
    val cp = cos(pitch)
    val sp = sin(pitch)
    val y2 = p.y * cp - z1 * sp
    val z2 = p.y * sp + z1 * cp
    return NetVec3(x1, y2, z2)
}

/** 球面斐波那契分布：任意节点数量都能均匀铺在球壳上。 */
private fun spherePositions(count: Int): List<NetVec3> {
    if (count == 0) return emptyList()
    if (count == 1) return listOf(NetVec3(0f, 0f, 0f))
    val golden = PI * (3.0 - sqrt(5.0))
    return List(count) { index ->
        // 用「纬度带中点」而不是把首尾放在两极：避免两个节点挤在球顶/球底。
        val y = 1f - ((index + 0.5f) / count) * 2f
        val ring = sqrt((1f - y * y).coerceAtLeast(0f))
        val theta = golden * index
        NetVec3(
            x = (cos(theta) * ring).toFloat(),
            y = y,
            z = (sin(theta) * ring).toFloat()
        )
    }
}

/** 星图里的经纬线：两条大圆（赤道 + 一条经线），给球体一点体积暗示。 */
private fun DrawScope.drawSphereCage(
    center: Offset,
    radius: Float,
    yaw: Float,
    pitch: Float,
    fullscreen: Boolean
) {
    val steps = 64
    val alpha = if (fullscreen) 0.14f else 0.11f
    val stroke = 1f
    fun ring(plane: Int): List<NetVec3> = List(steps + 1) { i ->
        val angle = (i.toFloat() / steps) * 2f * PI.toFloat()
        when (plane) {
            0 -> NetVec3(cos(angle), 0f, sin(angle))
            else -> NetVec3(0f, sin(angle), cos(angle))
        }
    }
    for (plane in 0..1) {
        val pts = ring(plane).map { p -> netProject(netRotate(p, yaw, pitch), center, radius) }
        for (i in 0 until steps) {
            drawLine(
                color = NetworkColors.link.copy(alpha = alpha),
                start = pts[i],
                end = pts[i + 1],
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
        }
    }
    // 两条淡淡的对角轨道弧：让星图不只是“球”，更像一张可旋转的网。
    for (tilt in listOf(0.42f, -0.55f)) {
        val path = Path()
        for (i in 0..steps) {
            val angle = (i.toFloat() / steps) * 2f * PI.toFloat()
            val p = NetVec3(cos(angle), sin(angle) * sin(tilt), sin(angle) * cos(tilt) * 0.92f)
            val q = netProject(netRotate(p, yaw, pitch), center, radius * 1.04f)
            if (i == 0) path.moveTo(q.x, q.y) else path.lineTo(q.x, q.y)
        }
        drawPath(path = path, color = NetworkColors.citation.copy(alpha = alpha * 0.7f), style = Stroke(width = stroke))
    }
}

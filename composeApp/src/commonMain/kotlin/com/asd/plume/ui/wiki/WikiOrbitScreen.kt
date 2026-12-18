package com.asd.plume.ui.wiki

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.asd.plume.domain.Topic
import com.asd.plume.ui.components.AppIcon
import com.asd.plume.ui.components.AppIconKind
import com.asd.plume.i18n.I18n
import com.asd.plume.ui.theme.Spacing
import com.asd.plume.wiki.PageKind
import com.asd.plume.wiki.ReferenceType
import com.asd.plume.wiki.WikiPage
import com.asd.plume.wiki.WikiRepository
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * 知识网络 · 沉浸式 3D 视图。
 *
 * 每个节点是一个文档，节点被摆在立方体的壳点上（8 角 → 12 棱中点 → 6 面心），
 * 拖拽旋转整个立方体，点击节点直接进入对应文档。
 *
 * 渲染是一个手写的小 3D 管线：立方体坐标 → 绕 Y（yaw）/ X（pitch）旋转 →
 * 透视投影 → 按深度排序（画家算法）→ Canvas 绘制，三端共用同一份实现。
 */
@Composable
fun WikiOrbitScreen(
    repository: WikiRepository,
    topics: List<Topic>,
    topicId: String?,
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit
) {
    val pages by repository.observePages().collectAsState()
    val graph by repository.observeGraph().collectAsState()
    val topic = topics.firstOrNull { it.id == topicId }

    val nodes = remember(pages, topicId) {
        pages.filter { topicId == null || it.topicId == topicId }
    }
    val positions = remember(nodes) { cubePositions(nodes.size) }

    var yaw by remember { mutableFloatStateOf(0.65f) }
    var pitch by remember { mutableFloatStateOf(-0.30f) }
    var dragging by remember { mutableStateOf(false) }

    // 空闲时缓慢自转：像悬浮在空间里的立方体；拖动时暂停。
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L && !dragging) {
                    val frames = ((now - last) / 16_000_000f).coerceIn(0f, 3f)
                    yaw += 0.0016f * frames
                }
                last = now
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF1E2370), Color(0xFF070914)),
                    radius = 1800f
                )
            )
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val width = constraints.maxWidth.toFloat()
            val height = constraints.maxHeight.toFloat()
            val center = Offset(width / 2f, height * 0.46f)
            val cubeRadius = min(width, height) * 0.265f
            val measurer = rememberTextMeasurer()
            val labelStyle = MaterialTheme.typography.labelSmall.copy(color = Color(0xFFDDE3FF))

            val projected = remember(yaw, pitch, nodes, positions, width, height) {
                positions.mapIndexed { index, point ->
                    val rotated = rotate(point, yaw, pitch)
                    ProjectedNode(
                        node = nodes[index],
                        center = Offset(
                            center.x + rotated.x * cubeRadius * perspective(rotated.z),
                            center.y + rotated.y * cubeRadius * perspective(rotated.z)
                        ),
                        depth = rotated.z,
                        scale = perspective(rotated.z)
                    )
                }
            }
            val byPath = remember(projected) { projected.associateBy { it.node.path } }
            // 点击命中：projected 每帧都在变（自转），key 用 Unit，通过 rememberUpdatedState 读最新值，
            // 否则 pointerInput 会被反复重建，点击永远无法完成。
            val latestProjected = rememberUpdatedState(projected)

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { dragging = true },
                            onDragEnd = { dragging = false },
                            onDragCancel = { dragging = false }
                        ) { change, drag ->
                            change.consume()
                            yaw += drag.x * 0.0075f
                            pitch = (pitch + drag.y * 0.006f).coerceIn(-1.1f, 1.1f)
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures { tap ->
                            val threshold = 44.dp.toPx()
                            val nodes = latestProjected.value
                            val hit = nodes.minByOrNull { (it.center - tap).getDistance() }
                            if (hit != null && (hit.center - tap).getDistance() <= threshold) {
                                onOpenPage(hit.node.path)
                            }
                        }
                    }
            ) {
                // 立方体线框
                cubeEdges().forEach { (a, b) ->
                    val pa = rotate(a, yaw, pitch)
                    val pb = rotate(b, yaw, pitch)
                    drawLine(
                        color = Color(0xFF7C89FF).copy(alpha = 0.14f),
                        start = project(pa, center, cubeRadius),
                        end = project(pb, center, cubeRadius),
                        strokeWidth = 1.2f
                    )
                }

                // 文档之间的引用边
                graph.edges.forEach { edge ->
                    val from = byPath[edge.sourceId] ?: return@forEach
                    val to = byPath[edge.targetId] ?: return@forEach
                    val alpha = (0.52f - (from.depth + to.depth) * 0.10f).coerceIn(0.12f, 0.48f)
                    drawLine(
                        color = if (edge.type == ReferenceType.Citation) {
                            Color(0xFFC3CCFF).copy(alpha = alpha)
                        } else {
                            Color(0xFF7C89FF).copy(alpha = alpha * 0.9f)
                        },
                        start = from.center,
                        end = to.center,
                        strokeWidth = if (edge.type == ReferenceType.Citation) 1.8f else 1.1f,
                        cap = StrokeCap.Round
                    )
                }

                // 节点（远→近）
                projected.sortedBy { it.depth }.forEach { node ->
                    val dot = 9f + (node.scale - 0.55f).coerceIn(0f, 1.2f) * 11f
                    val color = node.node.kind.nodeColor()
                    drawCircle(color = color.copy(alpha = 0.18f), radius = dot * 2.1f, center = node.center)
                    drawCircle(color = color, radius = dot, center = node.center)
                    drawCircle(color = Color.White.copy(alpha = 0.92f), radius = dot * 0.34f, center = node.center)

                    val label = measurer.measure(
                        text = node.node.title,
                        style = labelStyle,
                        overflow = TextOverflow.Ellipsis,
                        maxLines = 1,
                        constraints = androidx.compose.ui.unit.Constraints(maxWidth = (width * 0.32f).toInt())
                    )
                    drawText(
                        textLayoutResult = label,
                        topLeft = Offset(node.center.x - label.size.width / 2f, node.center.y + dot + 8f)
                    )
                }
            }
        }

        // 顶部：返回 + 网络名 + 说明
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // 沉浸式页面：顶部内容单独避让状态栏，否则标题会被状态栏裁掉
                .statusBarsPadding()
                .padding(horizontal = Spacing.md, vertical = Spacing.lg),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(Color.White.copy(alpha = 0.10f), CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                AppIcon(kind = AppIconKind.Back, size = 18.dp, tint = Color.White)
            }
            Spacer(modifier = Modifier.width(Spacing.md))
            Column {
                Text(
                    text = topic?.name ?: I18n.t("全部知识网络", "All knowledge networks"),
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White
                )
                Text(
                    text = topic?.description?.takeIf { it.isNotBlank() }
                        ?: I18n.t("拖动旋转立方体 · 点击节点进入文档", "Drag to rotate the cube · click a node to open its document"),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.62f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = Spacing.xxl),
            horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LegendDot(color = Color(0xFFC3CCFF), label = I18n.t("脚注引用", "Footnote citation"))
            LegendDot(color = Color(0xFF7C89FF), label = I18n.t("跨页链接", "Cross-page link"))
            LegendDot(color = Color.White.copy(alpha = 0.85f), label = I18n.t("${nodes.size} 个文档", "${nodes.size} documents"))
        }

        if (nodes.isEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(18.dp))
                    .padding(Spacing.xl)
            ) {
                Text(
                    text = I18n.t("这个知识网络还没有文档", "This network has no documents yet"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.7f)
                )
            }
        }
    }
}

private data class Vec3(val x: Float, val y: Float, val z: Float)

private data class ProjectedNode(
    val node: WikiPage,
    val center: Offset,
    val depth: Float,
    val scale: Float
)

/** 透视：z 越大越远、越小。 */
private fun perspective(z: Float): Float = 1.35f - z * 0.32f

private fun project(p: Vec3, center: Offset, radius: Float): Offset {
    val scale = perspective(p.z)
    return Offset(center.x + p.x * radius * scale, center.y + p.y * radius * scale)
}

private fun rotate(p: Vec3, yaw: Float, pitch: Float): Vec3 {
    val cy = cos(yaw)
    val sy = sin(yaw)
    val x1 = p.x * cy - p.z * sy
    val z1 = p.x * sy + p.z * cy
    val cp = cos(pitch)
    val sp = sin(pitch)
    val y2 = p.y * cp - z1 * sp
    val z2 = p.y * sp + z1 * cp
    return Vec3(x1, y2, z2)
}

/** 立方体 26 个壳点里「相邻」的两点连线（曼哈顿距离为 1）。 */
private fun cubeEdges(): List<Pair<Vec3, Vec3>> {
    val shell = shellPoints()
    val edges = mutableListOf<Pair<Vec3, Vec3>>()
    for (i in shell.indices) {
        for (j in i + 1 until shell.size) {
            val a = shell[i]
            val b = shell[j]
            if (abs(a.x - b.x) + abs(a.y - b.y) + abs(a.z - b.z) == 1f) edges += a to b
        }
    }
    return edges
}

private fun shellPoints(): List<Vec3> {
    val values = listOf(-1f, 0f, 1f)
    val points = mutableListOf<Vec3>()
    for (x in values) for (y in values) for (z in values) {
        if (x == 0f && y == 0f && z == 0f) continue
        points += Vec3(x, y, z)
    }
    // 角点优先，其次棱中点，最后面心
    return points.sortedBy { abs(it.x) + abs(it.y) + abs(it.z) }
}

/** 给 N 个文档分配壳点：角 → 棱 → 面；超出时复用并稍微内缩。 */
private fun cubePositions(count: Int): List<Vec3> {
    if (count == 0) return emptyList()
    val shell = shellPoints()
    return List(count) { index ->
        val base = shell[index % shell.size]
        if (index < shell.size) base else Vec3(base.x * 0.84f, base.y * 0.84f, base.z * 0.84f)
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .background(color, CircleShape)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.7f)
        )
    }
}

private fun PageKind.nodeColor(): Color = when (this) {
    PageKind.Entity -> Color(0xFF5AA2FF)
    PageKind.Comparison -> Color(0xFFA7B1FF)
    PageKind.Plan -> Color(0xFFC7D2FF)
    PageKind.Concept -> Color(0xFF7C89FF)
    PageKind.Overview, PageKind.Other -> Color(0xFF8E99BF)
}

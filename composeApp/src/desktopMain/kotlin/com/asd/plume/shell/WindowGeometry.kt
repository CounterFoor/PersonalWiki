package com.asd.plume.shell

import java.awt.GraphicsEnvironment
import java.awt.Toolkit

/** AWT 像素坐标（design D22：只在 AWT 像素空间里存和算，不碰 Compose 的 Dp）。 */
data class WindowBounds(val x: Int, val y: Int, val width: Int, val height: Int)

/** 与 DPI 无关的「逻辑像素」尺寸：最小尺寸要按屏幕缩放换算成物理像素后再用（D23）。 */
data class WindowSize(val width: Int, val height: Int)

/**
 * 窗口几何的纯计算 + 一层 AWT 适配。
 *
 * 纯函数部分（[intersectionArea]/[visibleFraction]/[restore]）不触碰 AWT，单测直接喂
 * 假的显示器列表；AWT 部分只在真正建窗口时调用，避免混合 DPI 下 Compose Dp 漂移（D22）。
 */
object WindowGeometry {

    /** 窗口至少要有 25% 落在某个工作区里，否则视为「拔掉显示器后的孤儿窗口」。 */
    const val MIN_VISIBLE_FRACTION = 0.25

    /** 宽高最多占工作区的 90%，给任务栏/标题栏留出余量（design D22）。 */
    const val MAX_WORKAREA_FRACTION = 0.9

    const val DEFAULT_WIDTH = 480
    const val DEFAULT_HEIGHT = 820

    /** 与旧 main.kt 的 `Dimension(380, 560)` 一致；实际最小值再按缩放换算（D23）。 */
    const val MIN_WIDTH = 380
    const val MIN_HEIGHT = 560

    fun intersectionArea(a: WindowBounds, b: WindowBounds): Long {
        val left = maxOf(a.x, b.x).toLong()
        val top = maxOf(a.y, b.y).toLong()
        val right = minOf(a.x + a.width, b.x + b.width).toLong()
        val bottom = minOf(a.y + a.height, b.y + b.height).toLong()
        if (right <= left || bottom <= top) return 0L
        return (right - left) * (bottom - top)
    }

    fun visibleFraction(bounds: WindowBounds, workAreas: List<WindowBounds>): Double {
        if (bounds.width <= 0 || bounds.height <= 0) return 0.0
        val own = bounds.width.toLong() * bounds.height.toLong()
        val visible = workAreas.sumOf { intersectionArea(bounds, it) }.coerceAtMost(own)
        return visible.toDouble() / own.toDouble()
    }

    fun isVisibleEnough(
        bounds: WindowBounds,
        workAreas: List<WindowBounds>,
        minVisibleFraction: Double = MIN_VISIBLE_FRACTION
    ): Boolean = visibleFraction(bounds, workAreas) >= minVisibleFraction

    /** 与窗口交集最大的工作区；都没有交集时退回 [fallback]（主屏工作区）。 */
    fun bestWorkArea(
        bounds: WindowBounds,
        workAreas: List<WindowBounds>,
        fallback: WindowBounds
    ): WindowBounds = workAreas.maxByOrNull { intersectionArea(bounds, it) }?.takeIf {
        intersectionArea(bounds, it) > 0
    } ?: fallback

    /** 工作区允许的最大窗口宽/高（90% 上限，D22）；显示器太小时保底 [MIN_WIDTH]/[MIN_HEIGHT]。 */
    fun maxWidth(area: WindowBounds): Int =
        maxOf(MIN_WIDTH, (area.width * MAX_WORKAREA_FRACTION).toInt())

    fun maxHeight(area: WindowBounds): Int =
        maxOf(MIN_HEIGHT, (area.height * MAX_WORKAREA_FRACTION).toInt())

    /**
     * 最小尺寸按屏幕缩放换算（D23）：150% 下 380 dp 要写成 570 px，否则内容会被挤爆。
     * [scale] 取窗口所在屏的 `defaultTransform.scaleX`。
     */
    fun minSizeFor(scale: Float): WindowSize {
        val safeScale = scale.coerceAtLeast(0.5f)
        return WindowSize(
            width = (MIN_WIDTH * safeScale).toInt().coerceAtLeast(1),
            height = (MIN_HEIGHT * safeScale).toInt().coerceAtLeast(1)
        )
    }

    /** 尺寸夹进 [MIN_WIDTH]..90% 工作区，再把位置拉回工作区内（保证标题栏可抓）。 */
    fun clampInto(bounds: WindowBounds, area: WindowBounds): WindowBounds {
        val width = bounds.width.coerceAtLeast(MIN_WIDTH).coerceAtMost(maxWidth(area))
        val height = bounds.height.coerceAtLeast(MIN_HEIGHT).coerceAtMost(maxHeight(area))
        val maxX = area.x + (area.width - width).coerceAtLeast(0)
        val maxY = area.y + (area.height - height).coerceAtLeast(0)
        return WindowBounds(
            x = bounds.x.coerceIn(area.x, maxX),
            y = bounds.y.coerceIn(area.y, maxY),
            width = width,
            height = height
        )
    }

    /**
     * 两段式恢复中的「决策」段：保存值还在某块屏幕上就沿用（夹进那块屏幕），
     * 否则回到默认大小并居中到主屏——不把窗口留在屏幕外（D22）。
     */
    fun restore(
        saved: WindowBounds?,
        workAreas: List<WindowBounds>,
        defaultBounds: WindowBounds,
        minVisibleFraction: Double = MIN_VISIBLE_FRACTION
    ): WindowBounds {
        val primary = workAreas.firstOrNull() ?: return defaultBounds
        if (saved == null || saved.width < MIN_WIDTH || saved.height < MIN_HEIGHT) {
            return clampInto(defaultBounds, primary)
        }
        if (!isVisibleEnough(saved, workAreas, minVisibleFraction)) {
            return clampInto(defaultBounds, primary)
        }
        return clampInto(saved, bestWorkArea(saved, workAreas, primary))
    }

    fun centered(workArea: WindowBounds, width: Int = DEFAULT_WIDTH, height: Int = DEFAULT_HEIGHT): WindowBounds =
        WindowBounds(
            x = workArea.x + ((workArea.width - width) / 2).coerceAtLeast(0),
            y = workArea.y + ((workArea.height - height) / 2).coerceAtLeast(0),
            width = width.coerceAtMost(maxWidth(workArea)),
            height = height.coerceAtMost(maxHeight(workArea))
        )

    // ---- AWT 适配（仅在有图形环境时调用） ----

    /** 各屏幕的**工作区**（已扣除任务栏/停靠栏），按系统顺序、主屏在前。 */
    fun screenWorkAreas(): List<WindowBounds> {
        val toolkit = Toolkit.getDefaultToolkit()
        return GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.mapNotNull { device ->
            val config = device.defaultConfiguration ?: return@mapNotNull null
            val bounds = config.bounds
            val insets = runCatching { toolkit.getScreenInsets(config) }.getOrNull()
            if (insets == null) {
                WindowBounds(bounds.x, bounds.y, bounds.width, bounds.height)
            } else {
                WindowBounds(
                    x = bounds.x + insets.left,
                    y = bounds.y + insets.top,
                    width = (bounds.width - insets.left - insets.right).coerceAtLeast(1),
                    height = (bounds.height - insets.top - insets.bottom).coerceAtLeast(1)
                )
            }
        }
    }

    fun defaultBounds(): WindowBounds {
        val areas = screenWorkAreas()
        val primary = areas.firstOrNull() ?: return WindowBounds(0, 0, DEFAULT_WIDTH, DEFAULT_HEIGHT)
        return centered(primary)
    }
}

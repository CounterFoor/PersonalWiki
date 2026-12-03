package com.asd.plume.shell

import java.util.prefs.Preferences

/**
 * 桌面外壳的偏好键集中地（design §6.1）。
 *
 * 节点沿用旧代码 `Preferences.userNodeForPackage(com.asd.plume.WindowPrefs::class.java)`
 * 解析出的 `com/asd/plume`，尺寸键也沿用旧的 `window.width`/`window.height`——
 * 升级后老用户上次的窗口大小不能丢，这是兼容性要求，不为了对齐文档改名。
 */
object DesktopPrefs {

    /** 与 `userNodeForPackage(com.asd.plume.X)` 等价；显式写出来避免被类名变化影响。 */
    const val NODE = "com/asd/plume"

    const val KEY_WINDOW_VALID = "window.valid"
    const val KEY_WINDOW_X = "window.x"
    const val KEY_WINDOW_Y = "window.y"
    const val KEY_WINDOW_WIDTH = "window.width"
    const val KEY_WINDOW_HEIGHT = "window.height"
    const val KEY_WINDOW_MAXIMIZED = "window.maximized"
    const val KEY_CLOSE_BEHAVIOR = "close.behavior"
    const val KEY_ASSOC_PROMPT = "assoc.prompt"
    const val KEY_ASSOC_PREV_DEFAULT = "assoc.prevDefault"
    const val KEY_LAST_DIR = "open.lastDir"
    const val KEY_PANE_SIDEBAR = "pane.sidebar"
    const val KEY_PANE_LIST = "pane.list"
    const val KEY_PANE_INSPECTOR = "pane.inspector"

    /** 测试可传入自己的节点，避免污染真实用户偏好。 */
    fun node(preferences: Preferences = Preferences.userRoot().node(NODE)): Preferences = preferences

    fun readCloseBehavior(preferences: Preferences = node()): CloseBehavior =
        CloseBehavior.fromPref(preferences.get(KEY_CLOSE_BEHAVIOR, null))

    fun writeCloseBehavior(behavior: CloseBehavior, preferences: Preferences = node()) {
        preferences.put(KEY_CLOSE_BEHAVIOR, behavior.prefValue)
        preferences.flush()
    }

    fun readWindowValid(preferences: Preferences = node()): Boolean =
        preferences.getBoolean(KEY_WINDOW_VALID, false)

    fun readWindowBounds(preferences: Preferences = node()): WindowBounds? {
        if (!preferences.getBoolean(KEY_WINDOW_VALID, false)) return null
        val width = preferences.getInt(KEY_WINDOW_WIDTH, 0)
        val height = preferences.getInt(KEY_WINDOW_HEIGHT, 0)
        if (width <= 0 || height <= 0) return null
        return WindowBounds(
            x = preferences.getInt(KEY_WINDOW_X, 0),
            y = preferences.getInt(KEY_WINDOW_Y, 0),
            width = width,
            height = height
        )
    }

    fun writeWindowBounds(bounds: WindowBounds, maximized: Boolean, preferences: Preferences = node()) {
        preferences.putBoolean(KEY_WINDOW_VALID, true)
        preferences.putInt(KEY_WINDOW_X, bounds.x)
        preferences.putInt(KEY_WINDOW_Y, bounds.y)
        preferences.putInt(KEY_WINDOW_WIDTH, bounds.width)
        preferences.putInt(KEY_WINDOW_HEIGHT, bounds.height)
        preferences.putBoolean(KEY_WINDOW_MAXIMIZED, maximized)
        preferences.flush()
    }

    fun readMaximized(preferences: Preferences = node()): Boolean =
        preferences.getBoolean(KEY_WINDOW_MAXIMIZED, false)

    /**
     * 三栏宽度：只在拖拽结束时写一次，读回时 clamp，避免脏数据把布局算塌。
     * 0 视为「没存过」，回落到默认值。
     */
    fun readPaneWidths(preferences: Preferences = node()): Triple<Int, Int, Int> = Triple(
        preferences.getInt(KEY_PANE_SIDEBAR, 0),
        preferences.getInt(KEY_PANE_LIST, 0),
        preferences.getInt(KEY_PANE_INSPECTOR, 0)
    )

    fun writePaneWidths(sidebar: Int, list: Int, inspector: Int, preferences: Preferences = node()) {
        preferences.putInt(KEY_PANE_SIDEBAR, sidebar)
        preferences.putInt(KEY_PANE_LIST, list)
        preferences.putInt(KEY_PANE_INSPECTOR, inspector)
        preferences.flush()
    }
}

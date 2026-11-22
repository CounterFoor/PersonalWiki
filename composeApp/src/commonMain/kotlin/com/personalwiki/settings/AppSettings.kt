package com.personalwiki.settings

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { System, Light, Dark }

/**
 * 全局界面偏好。
 *
 * 目前只保存在内存里（重启回到默认值）；后续接 SQLDelight / DataStore 时，
 * 在 [setThemeMode] 里追加一次写入、在构造时读回即可，调用方不用改。
 */
class AppSettings {
    private val _themeMode = MutableStateFlow(ThemeMode.System)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
    }
}

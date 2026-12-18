package com.asd.plume.settings

import com.asd.plume.i18n.AppLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { System, Light, Dark }

/**
 * 「减少动态效果」取值。
 *
 * - [System]：跟随系统的无障碍开关（默认）；
 * - [On]：强制关闭所有转场与循环动画（页面直接切换、头图静止、按压缩放关闭）；
 * - [Off]：强制开启动画（系统开关开着、但用户希望在羽记里保留动效时用）。
 */
enum class MotionPreference { System, On, Off }

/**
 * 全局界面偏好。
 *
 * 目前只保存在内存里（重启回到默认值）；后续接 SQLDelight / DataStore 时，
 * 在 [setThemeMode] / [setMotion] 里追加一次写入、在构造时读回即可，调用方不用改。
 */
class AppSettings {
    private val _themeMode = MutableStateFlow(ThemeMode.System)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _motion = MutableStateFlow(MotionPreference.System)
    val motion: StateFlow<MotionPreference> = _motion.asStateFlow()

    private val _language = MutableStateFlow(AppLanguage.System)
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
    }

    fun setMotion(preference: MotionPreference) {
        _motion.value = preference
    }

    fun setLanguage(mode: AppLanguage) {
        _language.value = mode
    }
}

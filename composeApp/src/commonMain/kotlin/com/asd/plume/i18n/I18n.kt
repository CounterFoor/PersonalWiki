package com.asd.plume.i18n

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.asd.plume.platform.systemLanguageTag

/**
 * 界面语言偏好（设置页可切换）。
 *
 * - [System]：跟随系统语言（默认）——中文系统显示中文，其余显示英文；
 * - [Chinese] / [English]：强制指定。
 */
enum class AppLanguage { System, Chinese, English }

/** 实际生效的界面语言。 */
enum class UiLanguage { Chinese, English }

/** 跟随系统语言判定：BCP-47 标签以 `zh` 开头视为中文，其余保持英文。 */
fun systemUiLanguage(): UiLanguage =
    if (systemLanguageTag().startsWith("zh", ignoreCase = true)) UiLanguage.Chinese else UiLanguage.English

fun resolveUiLanguage(mode: AppLanguage): UiLanguage = when (mode) {
    AppLanguage.System -> systemUiLanguage()
    AppLanguage.Chinese -> UiLanguage.Chinese
    AppLanguage.English -> UiLanguage.English
}

/**
 * 极简的双语文本入口。
 *
 * [t] 读取 [language] 这个 Compose 状态——所有在组合期调用它的界面都会在切换语言时自动重组；
 * 非组合代码（如顶栏菜单构造）也能直接调用。默认中文，`App()` 会根据设置把它切到实际生效的语言。
 *
 * 约定：调用点写成 `I18n.t("中文原文", "English copy")`，让译文和原文待在一起，review 时一眼能对照。
 */
object I18n {
    var language: UiLanguage by mutableStateOf(UiLanguage.Chinese)

    fun t(zh: String, en: String): String = if (language == UiLanguage.English) en else zh

    /** 带占位参数的双语文本：`tf("删除「{0}」？", "Delete “{0}”?", title)`。 */
    fun tf(zh: String, en: String, vararg args: Any?): String {
        val pattern = if (language == UiLanguage.English) en else zh
        return Regex("\\{(\\d+)\\}").replace(pattern) { match ->
            args.getOrNull(match.groupValues[1].toInt())?.toString() ?: match.value
        }
    }
}

/** 组合内简写：`val t = rememberStrings()` 后 `t("中文", "English")`。 */
@androidx.compose.runtime.Composable
fun rememberStrings(): (zh: String, en: String) -> String = { zh, en -> I18n.t(zh, en) }

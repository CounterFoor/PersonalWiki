package com.asd.plume.platform

/** Human-readable name of the current platform, e.g. "Android 36". */
expect val platformName: String

/** Current wall-clock time in epoch milliseconds. */
expect fun nowMillis(): Long

/**
 * Whether this build runs as a desktop app (JVM / Windows / macOS / Linux).
 *
 * 只用于「桌面端更顺手、移动端不该有」的交互默认值（design D10：保存后停留在编辑器）。
 * 移动端与鸿蒙必须保持 false——它们保存后仍然返回列表。
 */
expect val isDesktopPlatform: Boolean

/** BCP-47 language tag of the system UI language, e.g. "zh-CN" / "en-US". */
expect fun systemLanguageTag(): String

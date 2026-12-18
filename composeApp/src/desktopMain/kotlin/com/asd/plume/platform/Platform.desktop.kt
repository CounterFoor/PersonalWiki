package com.asd.plume.platform

actual val platformName: String = "Desktop ${System.getProperty("os.name")} ${System.getProperty("os.version")}"

actual fun nowMillis(): Long = System.currentTimeMillis()

actual val isDesktopPlatform: Boolean = true

actual fun systemLanguageTag(): String = java.util.Locale.getDefault().toLanguageTag()

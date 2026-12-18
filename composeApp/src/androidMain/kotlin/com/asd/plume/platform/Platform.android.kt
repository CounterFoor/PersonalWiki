package com.asd.plume.platform

import android.os.Build

actual val platformName: String = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

actual fun nowMillis(): Long = System.currentTimeMillis()

actual val isDesktopPlatform: Boolean = false

actual fun systemLanguageTag(): String = java.util.Locale.getDefault().toLanguageTag()

package com.personalwiki.platform

import android.os.Build

actual val platformName: String = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

actual fun nowMillis(): Long = System.currentTimeMillis()

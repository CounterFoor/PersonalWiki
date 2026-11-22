package com.personalwiki.platform

import kotlin.time.Clock
import kotlin.time.ExperimentalTime

actual val platformName: String = "HarmonyOS"

@OptIn(ExperimentalTime::class)
actual fun nowMillis(): Long = Clock.System.now().toEpochMilliseconds()

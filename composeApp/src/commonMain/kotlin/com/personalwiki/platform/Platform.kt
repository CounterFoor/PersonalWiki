package com.personalwiki.platform

/** Human-readable name of the current platform, e.g. "Android 36". */
expect val platformName: String

/** Current wall-clock time in epoch milliseconds. */
expect fun nowMillis(): Long

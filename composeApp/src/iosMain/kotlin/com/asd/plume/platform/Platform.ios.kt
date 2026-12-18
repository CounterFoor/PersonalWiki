package com.asd.plume.platform

import platform.Foundation.NSDate
import platform.Foundation.NSLocale
import platform.Foundation.timeIntervalSince1970
import platform.UIKit.UIDevice

actual val platformName: String
    get() = "${UIDevice.currentDevice.systemName()} ${UIDevice.currentDevice.systemVersion}"

actual fun nowMillis(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()

actual val isDesktopPlatform: Boolean = false

actual fun systemLanguageTag(): String =
    (NSLocale.preferredLanguages.firstOrNull() as? String) ?: "en"

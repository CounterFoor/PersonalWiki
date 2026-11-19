package com.personalwiki.util

/**
 * Formats [timestamp] as a short, human-friendly label relative to [now].
 * Pure common code so it can be unit tested on every target.
 */
fun relativeTimeLabel(now: Long, timestamp: Long): String {
    val diff = now - timestamp
    if (diff < 0) return "刚刚"

    val minutes = diff / 60_000
    val hours = diff / 3_600_000
    val days = diff / 86_400_000

    return when {
        minutes < 1 -> "刚刚"
        minutes < 60 -> "${minutes} 分钟前"
        hours < 24 -> "${hours} 小时前"
        days < 30 -> "${days} 天前"
        else -> "${days / 30} 个月前"
    }
}

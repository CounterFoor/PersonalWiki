package com.personalwiki.util

import kotlin.test.Test
import kotlin.test.assertEquals

class TimeFormatTest {

    private val now = 1_760_000_000_000L

    @Test
    fun justNowForRecentTimestamps() {
        assertEquals("刚刚", relativeTimeLabel(now, now - 30_000))
    }

    @Test
    fun minutes() {
        assertEquals("5 分钟前", relativeTimeLabel(now, now - 5 * 60_000))
    }

    @Test
    fun hours() {
        assertEquals("3 小时前", relativeTimeLabel(now, now - 3 * 3_600_000))
    }

    @Test
    fun days() {
        assertEquals("2 天前", relativeTimeLabel(now, now - 2 * 86_400_000))
    }

    @Test
    fun months() {
        assertEquals("2 个月前", relativeTimeLabel(now, now - 62L * 86_400_000))
    }
}

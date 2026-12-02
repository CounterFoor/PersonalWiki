package com.asd.plume.platform

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 桌面端数据目录的三平台推导 + 老目录迁移。
 *
 * 这些断言是「Windows 适配」的回归护栏：目录写错一次，用户就会看到空库（等于丢数据）。
 */
class DesktopPathsTest {

    private val home = "C:\\Users\\tester"
    private val created = mutableListOf<File>()

    @AfterTest
    fun cleanup() {
        created.forEach { it.deleteRecursively() }
    }

    private fun tempDir(prefix: String): File =
        java.nio.file.Files.createTempDirectory(prefix).toFile().also { created += it }

    @Test
    fun `windows uses roaming app data`() {
        val path = DesktopPaths.dataDirPath(
            osName = "Windows 11",
            env = mapOf("APPDATA" to "C:\\Users\\tester\\AppData\\Roaming"),
            home = home
        )
        assertTrue(path.endsWith("AppData\\Roaming\\ASD\\Plume"), path)
    }

    @Test
    fun `windows falls back when APPDATA missing`() {
        val path = DesktopPaths.dataDirPath("Windows 10", emptyMap(), home)
        assertTrue(path.contains("AppData\\Roaming\\ASD\\Plume"), path)
    }

    @Test
    fun `macos uses application support`() {
        val path = DesktopPaths.dataDirPath("Mac OS X", emptyMap(), "/Users/tester")
        assertEquals("/Users/tester/Library/Application Support/Plume", path)
    }

    @Test
    fun `linux honours XDG_DATA_HOME`() {
        val path = DesktopPaths.dataDirPath(
            "Linux",
            mapOf("XDG_DATA_HOME" to "/data/xdg"),
            "/home/tester"
        )
        assertEquals("/data/xdg/plume", path)
    }

    @Test
    fun `linux defaults to local share`() {
        val path = DesktopPaths.dataDirPath("Linux", emptyMap(), "/home/tester")
        assertEquals("/home/tester/.local/share/plume", path)
    }

    @Test
    fun `migrates legacy db and images once`() {
        val legacy = tempDir("legacy")
        val target = tempDir("target")
        File(legacy, "plume.db").writeText("db-bytes")
        File(legacy, "images").mkdirs()
        File(legacy, "images/pic-1.png").writeBytes(byteArrayOf(1, 2, 3))

        assertTrue(DesktopPaths.migrateLegacy(target, legacy))
        assertEquals("db-bytes", File(target, "plume.db").readText())
        assertTrue(File(target, "images/pic-1.png").isFile)

        // 第二次调用不能再覆盖用户已经写过的新库
        File(target, "plume.db").writeText("new-bytes")
        assertFalse(DesktopPaths.migrateLegacy(target, legacy))
        assertEquals("new-bytes", File(target, "plume.db").readText())
    }

    @Test
    fun `does nothing without legacy db`() {
        val legacy = tempDir("empty-legacy")
        val target = tempDir("empty-target")
        assertFalse(DesktopPaths.migrateLegacy(target, legacy))
        assertFalse(File(target, "plume.db").exists())
    }
}

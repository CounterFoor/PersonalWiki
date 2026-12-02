package com.asd.plume.shell

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 启动参数解析（design D18）。
 *
 * 双击 `.md` 时 Windows 会把路径作为普通参数传进来，也可能带 `--open`；
 * 安装器/脚本则用 `--associate` / `--unassociate` / `--version`。
 * 解析必须是纯函数：不读文件系统、不碰窗口。
 */
class DesktopArgsTest {

    @Test
    fun emptyArgumentsMeanNormalStart() {
        val parsed = DesktopArgs.parse(emptyArray())
        assertTrue(parsed.paths.isEmpty())
        assertFalse(parsed.isCli)
    }

    @Test
    fun barePathIsAnOpenRequest() {
        val parsed = DesktopArgs.parse(arrayOf("C:\\Users\\me\\notes\\想法.md"))
        assertEquals(listOf("C:\\Users\\me\\notes\\想法.md"), parsed.paths)
        assertFalse(parsed.isCli)
    }

    @Test
    fun openFlagAcceptsNextArgumentAndEqualsForm() {
        val spaced = DesktopArgs.parse(arrayOf("--open", "D:\\a.md"))
        assertEquals(listOf("D:\\a.md"), spaced.paths)

        val equals = DesktopArgs.parse(arrayOf("--open=D:\\b.md"))
        assertEquals(listOf("D:\\b.md"), equals.paths)

        // 路径里的空格由启动器直接作为一个 argv 元素传进来，解析器原样保留
        val spacedPath = DesktopArgs.parse(arrayOf("--open", "C:\\Program Files\\x y.md"))
        assertEquals(listOf("C:\\Program Files\\x y.md"), spacedPath.paths)
    }

    @Test
    fun cliFlagsAreRecognized() {
        assertTrue(DesktopArgs.parse(arrayOf("--version")).version)
        assertTrue(DesktopArgs.parse(arrayOf("-v")).version)
        assertTrue(DesktopArgs.parse(arrayOf("--associate")).associate)
        assertTrue(DesktopArgs.parse(arrayOf("--unassociate")).unassociate)
        assertTrue(DesktopArgs.parse(arrayOf("--status")).status)

        // --version 是纯 CLI：即使带了路径也不该去抢窗口
        val parsed = DesktopArgs.parse(arrayOf("--version", "a.md"))
        assertTrue(parsed.version)
        assertTrue(parsed.isCli)
    }

    @Test
    fun statusAndDryRunAreCliOnlyAndNeverOpenAWindow() {
        val status = DesktopArgs.parse(arrayOf("--status"))
        assertTrue(status.isCli)
        assertFalse(status.dryRun)

        val dryRun = DesktopArgs.parse(arrayOf("--associate", "--dry-run"))
        assertTrue(dryRun.associate)
        assertTrue(dryRun.dryRun)
        assertTrue(dryRun.isCli)

        // dry-run 不改变关联，也不该被当成普通启动去抢窗口
        val onlyDryRun = DesktopArgs.parse(arrayOf("--dry-run"))
        assertTrue(onlyDryRun.dryRun)
        assertFalse(onlyDryRun.isCli, "单独的 --dry-run 没有可执行的 CLI 动作")
    }

    @Test
    fun reportPathIsAcceptedInBothForms() {
        val spaced = DesktopArgs.parse(arrayOf("--associate", "--report", "C:\\\\Temp\\\\assoc.txt"))
        assertEquals("C:\\\\Temp\\\\assoc.txt", spaced.reportPath)

        val equals = DesktopArgs.parse(arrayOf("--status", "--report=C:\\\\Temp\\\\status.txt"))
        assertEquals("C:\\\\Temp\\\\status.txt", equals.reportPath)

        // --report 必须吃掉后面的值，不能把它当成待打开的 .md 路径
        assertTrue(spaced.paths.isEmpty(), spaced.paths.toString())
    }

    @Test
    fun pathsAreDeduplicatedAndCapped() {
        val duplicate = DesktopArgs.parse(arrayOf("a.md", "a.md", "--open", "a.md"))
        assertEquals(listOf("a.md"), duplicate.paths)

        val many = (1..12).map { "n$it.md" }.toTypedArray()
        val parsed = DesktopArgs.parse(many)
        assertEquals(DesktopArgs.MAX_OPEN_PATHS, parsed.paths.size)
        assertEquals(4, parsed.droppedPaths)
    }

    @Test
    fun unknownFlagsAreReportedNotTreatedAsPaths() {
        val parsed = DesktopArgs.parse(arrayOf("--wat", "a.md"))
        assertEquals(listOf("a.md"), parsed.paths)
        assertEquals(listOf("--wat"), parsed.unknown)
        assertFalse(parsed.isCli)
    }
}

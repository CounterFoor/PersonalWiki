package com.asd.plume.platform

import java.io.File

/**
 * 桌面端（Windows / macOS / Linux）的应用数据目录。
 *
 * 早期版本把库放在 `~/.plume/`，那是「跨平台偷懒」的写法：Windows 用户不会去
 * `C:\Users\XXX\.plume` 找备份，也不在「应用数据」里，卸载/漫游都拿不到。
 * 现在按各系统惯例落位：
 *
 * | 系统 | 数据目录 |
 * | --- | --- |
 * | Windows | `%APPDATA%\ASD\Plume`（通常是 `C:\Users\XXX\AppData\Roaming\ASD\Plume`） |
 * | macOS | `~/Library/Application Support/Plume` |
 * | Linux | `$XDG_DATA_HOME/plume`，缺省 `~/.local/share/plume` |
 *
 * 首次启动会从 `~/.plume` 迁移（只搬 `plume.db` 与 `images/`，老目录保留不动），
 * 因此升级用户不会丢笔记，也不会因为「找不到库」被当成新用户重新播种。
 *
 * 所有函数都接受 `osName / env / home` 参数而不是直接读环境，方便单元测试
 * （`DesktopPathsTest` 用 Windows / macOS / Linux 三套参数各验一遍）。
 */
object DesktopPaths {

    /** 应用数据目录（不存在就创建）。 */
    fun dataDir(
        osName: String = System.getProperty("os.name"),
        env: Map<String, String> = System.getenv(),
        home: String = System.getProperty("user.home")
    ): File = File(dataDirPath(osName, env, home)).apply { mkdirs() }

    /** 纯路径计算，不碰文件系统——测试用这个。 */
    fun dataDirPath(osName: String, env: Map<String, String>, home: String): String {
        val os = osName.lowercase()
        return when {
            os.contains("win") -> {
                val roaming = env["APPDATA"] ?: "$home\\AppData\\Roaming"
                "$roaming\\ASD\\Plume"
            }

            os.contains("mac") -> "$home/Library/Application Support/Plume"

            else -> {
                val dataHome = env["XDG_DATA_HOME"]?.takeIf { it.isNotBlank() }
                    ?: "$home/.local/share"
                "$dataHome/plume"
            }
        }
    }

    /** 老版本数据目录，只用于迁移。 */
    fun legacyDir(home: String = System.getProperty("user.home")): File =
        File(home, ".plume")

    /**
     * 把老目录里的库与图片搬到新目录。
     *
     * 规则：目标库已存在就完全不动（用户已经在新目录里写过数据）；老库不存在则什么都不做。
     * 返回是否真的迁移过，供启动日志/测试断言。
     */
    fun migrateLegacy(targetDir: File, legacyDir: File = legacyDir()): Boolean {
        val targetDb = File(targetDir, "plume.db")
        val legacyDb = File(legacyDir, "plume.db")
        if (targetDb.exists() || !legacyDb.isFile) return false

        targetDir.mkdirs()
        legacyDb.copyTo(targetDb, overwrite = false)
        // sqlite 的 -wal / -shm 也要带走，否则迁移后可能丢最近的写入
        listOf("plume.db-wal", "plume.db-shm").forEach { name ->
            val side = File(legacyDir, name)
            if (side.isFile) side.copyTo(File(targetDir, name), overwrite = false)
        }
        val legacyImages = File(legacyDir, "images")
        if (legacyImages.isDirectory) {
            legacyImages.copyRecursively(File(targetDir, "images"), overwrite = false)
        }
        return true
    }

    fun databaseFile(dir: File = dataDir()): File = File(dir, "plume.db")

    fun imagesDir(dir: File = dataDir()): File = File(dir, "images").apply { mkdirs() }
}

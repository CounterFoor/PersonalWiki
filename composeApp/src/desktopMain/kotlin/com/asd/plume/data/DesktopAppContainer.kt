package com.asd.plume.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.asd.plume.cloud.FileCloudStateStore
import com.asd.plume.cloud.createPlatformCloudTransport
import com.asd.plume.db.PlumeDb
import com.asd.plume.di.AppContainer
import com.asd.plume.di.DefaultAppContainer
import com.asd.plume.platform.DesktopPaths
import com.asd.plume.platform.DesktopShareService
import com.asd.plume.settings.AppSettings
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Desktop 侧装配：库文件放在各系统惯例的应用数据目录里，跨启动保留。
 *
 * - Windows：`%APPDATA%\ASD\Plume\plume.db`
 * - macOS：`~/Library/Application Support/Plume/plume.db`
 * - Linux：`$XDG_DATA_HOME/plume/plume.db`
 *
 * 首次启动会从老目录 `~/.plume` 迁移（见 [DesktopPaths.migrateLegacy]）。
 *
 * JDBC 驱动会在打开连接时创建空文件，因此必须在建驱动之前判断「文件是否原本不存在」，
 * 只有首启动才建表，避免第二次启动时 CREATE TABLE 报 already exists。
 */
fun createDesktopAppContainer(
    databaseFile: File = DesktopPaths.databaseFile()
): AppContainer = createDesktopShellContainer(databaseFile).app

/**
 * 可关闭的桌面容器：应用最小化/隐藏到托盘期间数据库连接保持打开（D9），
 * 真正退出时由 `DesktopShell.quitApp()` 调 [DesktopShellContainer.close] 释放连接。
 *
 * 返回的 [DesktopShellContainer.app] 就是原来的 [AppContainer]，Compose 侧无需感知包装。
 */
fun createDesktopShellContainer(
    databaseFile: File = DesktopPaths.databaseFile()
): DesktopShellContainer {
    DesktopPaths.migrateLegacy(databaseFile.parentFile ?: DesktopPaths.dataDir())
    databaseFile.parentFile?.mkdirs()
    val isFreshDatabase = !databaseFile.exists()
    val driver: SqlDriver = JdbcSqliteDriver("jdbc:sqlite:${databaseFile.absolutePath}")
    if (isFreshDatabase) {
        PlumeDb.Schema.create(driver)
    }
    // 老库补齐：新增的表与列（topic / topic_id）由此保证存在
    SchemaUpgrade.ensure(driver)
    val delegate = DefaultAppContainer(
        noteRepository = SqlDelightNoteRepository(driver),
        wikiRepository = SqlDelightWikiRepository(driver),
        topicRepository = SqlDelightTopicRepository(driver),
        settings = AppSettings(),
        // Windows / macOS / Linux 的「分享」= 复制到系统剪贴板
        shareService = DesktopShareService(),
        cloudTransport = createPlatformCloudTransport(),
        // 同步状态与库文件放在同一目录：<dataDir>/cloud-sync.json
        cloudStateStore = FileCloudStateStore(
            File(databaseFile.parentFile ?: DesktopPaths.dataDir(), "cloud-sync.json")
        )
    )
    return DesktopShellContainer(delegate, driver)
}

/** [AppContainer] 的可关闭包装；`close()` 幂等，重复退出不会二次关库。 */
class DesktopShellContainer internal constructor(
    val app: AppContainer,
    private val driver: SqlDriver
) : AutoCloseable {
    private val closed = AtomicBoolean(false)

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            runCatching { driver.close() }
        }
    }
}

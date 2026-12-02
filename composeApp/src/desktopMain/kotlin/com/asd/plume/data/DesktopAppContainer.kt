package com.asd.plume.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.asd.plume.db.PlumeDb
import com.asd.plume.di.AppContainer
import com.asd.plume.di.DefaultAppContainer
import com.asd.plume.platform.DesktopPaths
import com.asd.plume.platform.DesktopShareService
import com.asd.plume.settings.AppSettings
import java.io.File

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
): AppContainer {
    DesktopPaths.migrateLegacy(databaseFile.parentFile ?: DesktopPaths.dataDir())
    databaseFile.parentFile?.mkdirs()
    val isFreshDatabase = !databaseFile.exists()
    val driver: SqlDriver = JdbcSqliteDriver("jdbc:sqlite:${databaseFile.absolutePath}")
    if (isFreshDatabase) {
        PlumeDb.Schema.create(driver)
    }
    // 老库补齐：新增的表与列（topic / topic_id）由此保证存在
    SchemaUpgrade.ensure(driver)
    return DefaultAppContainer(
        noteRepository = SqlDelightNoteRepository(driver),
        wikiRepository = SqlDelightWikiRepository(driver),
        topicRepository = SqlDelightTopicRepository(driver),
        settings = AppSettings(),
        // Windows / macOS / Linux 的「分享」= 复制到系统剪贴板
        shareService = DesktopShareService()
    )
}

package com.personalwiki.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.personalwiki.db.PersonalWikiDb
import com.personalwiki.domain.NoteRepository
import java.io.File

/**
 * Desktop 侧持久化入口：库文件在用户目录下，跨启动保留。
 *
 * JDBC 驱动会在打开连接时创建空文件，因此必须在建驱动之前判断"文件是否原本不存在"，
 * 只有首启动才建表，避免第二次启动时 CREATE TABLE 报 "already exists"。
 */
fun createDesktopNoteRepository(
    databaseFile: File = defaultDatabaseFile()
): NoteRepository {
    databaseFile.parentFile?.mkdirs()
    val isFreshDatabase = !databaseFile.exists()
    val driver: SqlDriver = JdbcSqliteDriver("jdbc:sqlite:${databaseFile.absolutePath}")
    if (isFreshDatabase) {
        PersonalWikiDb.Schema.create(driver)
    }
    return SqlDelightNoteRepository(driver)
}

private fun defaultDatabaseFile(): File =
    File(System.getProperty("user.home"), ".personalwiki/personalwiki.db")

package com.personalwiki.data

import app.cash.sqldelight.driver.native.NativeSqliteDriver
import com.personalwiki.db.PersonalWikiDb
import com.personalwiki.domain.NoteRepository

/**
 * iOS 侧持久化入口：库文件由 NativeSqliteDriver 放到应用沙盒的 Documents 目录。
 */
fun createIosNoteRepository(): NoteRepository =
    SqlDelightNoteRepository(
        NativeSqliteDriver(
            schema = PersonalWikiDb.Schema,
            name = DATABASE_NAME
        )
    )

private const val DATABASE_NAME = "personalwiki.db"

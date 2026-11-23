package com.personalwiki.data

import android.content.Context
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.personalwiki.db.PersonalWikiDb
import com.personalwiki.domain.NoteRepository

/**
 * Android 侧持久化入口：库文件落在应用私有目录（context.databasesDir）。
 * 卸载应用即清除，不涉及权限声明。
 */
fun createAndroidNoteRepository(context: Context): NoteRepository =
    SqlDelightNoteRepository(
        AndroidSqliteDriver(
            schema = PersonalWikiDb.Schema,
            context = context,
            name = DATABASE_NAME
        )
    )

private const val DATABASE_NAME = "personalwiki.db"

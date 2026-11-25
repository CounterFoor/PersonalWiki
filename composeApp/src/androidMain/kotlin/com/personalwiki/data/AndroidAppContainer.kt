package com.personalwiki.data

import android.content.Context
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.personalwiki.db.PersonalWikiDb
import com.personalwiki.di.AppContainer
import com.personalwiki.di.DefaultAppContainer
import com.personalwiki.settings.AppSettings

/**
 * Android 侧装配：笔记与维基共用一个数据库连接。
 * 库文件落在应用私有目录（context.databasesDir），卸载即清除。
 */
fun createAndroidAppContainer(context: Context): AppContainer {
    val driver = AndroidSqliteDriver(
        schema = PersonalWikiDb.Schema,
        context = context,
        name = DATABASE_NAME
    )
    SchemaUpgrade.ensure(driver)
    return DefaultAppContainer(
        noteRepository = SqlDelightNoteRepository(driver),
        wikiRepository = SqlDelightWikiRepository(driver),
        topicRepository = SqlDelightTopicRepository(driver),
        settings = AppSettings()
    )
}

private const val DATABASE_NAME = "personalwiki.db"

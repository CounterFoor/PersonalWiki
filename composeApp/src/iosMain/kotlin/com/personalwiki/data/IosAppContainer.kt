package com.personalwiki.data

import app.cash.sqldelight.driver.native.NativeSqliteDriver
import com.personalwiki.db.PersonalWikiDb
import com.personalwiki.di.AppContainer
import com.personalwiki.di.DefaultAppContainer
import com.personalwiki.settings.AppSettings

/** iOS 侧装配：库文件由 NativeSqliteDriver 放到应用沙盒的 Documents 目录。 */
fun createIosAppContainer(): AppContainer {
    val driver = NativeSqliteDriver(
        schema = PersonalWikiDb.Schema,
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

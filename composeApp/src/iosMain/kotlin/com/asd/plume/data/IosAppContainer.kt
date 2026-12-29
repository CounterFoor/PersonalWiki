package com.asd.plume.data

import app.cash.sqldelight.driver.native.NativeSqliteDriver
import com.asd.plume.cloud.UserDefaultsCloudStateStore
import com.asd.plume.cloud.createPlatformCloudTransport
import com.asd.plume.db.PlumeDb
import com.asd.plume.di.AppContainer
import com.asd.plume.di.DefaultAppContainer
import com.asd.plume.settings.AppSettings

/** iOS 侧装配：库文件由 NativeSqliteDriver 放到应用沙盒的 Documents 目录。 */
fun createIosAppContainer(): AppContainer {
    val driver = NativeSqliteDriver(
        schema = PlumeDb.Schema,
        name = DATABASE_NAME
    )
    SchemaUpgrade.ensure(driver)
    return DefaultAppContainer(
        noteRepository = SqlDelightNoteRepository(driver),
        wikiRepository = SqlDelightWikiRepository(driver),
        topicRepository = SqlDelightTopicRepository(driver),
        settings = AppSettings(),
        cloudTransport = createPlatformCloudTransport(),
        cloudStateStore = UserDefaultsCloudStateStore()
    )
}

private const val DATABASE_NAME = "plume.db"

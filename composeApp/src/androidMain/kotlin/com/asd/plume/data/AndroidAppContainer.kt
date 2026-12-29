package com.asd.plume.data

import android.content.Context
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.asd.plume.cloud.SharedPreferencesCloudStateStore
import com.asd.plume.cloud.createPlatformCloudTransport
import com.asd.plume.db.PlumeDb
import com.asd.plume.di.AppContainer
import com.asd.plume.di.DefaultAppContainer
import com.asd.plume.settings.AppSettings

/**
 * Android 侧装配：笔记与维基共用一个数据库连接。
 * 库文件落在应用私有目录（context.databasesDir），卸载即清除。
 */
fun createAndroidAppContainer(context: Context): AppContainer {
    val driver = AndroidSqliteDriver(
        schema = PlumeDb.Schema,
        context = context,
        name = DATABASE_NAME
    )
    SchemaUpgrade.ensure(driver)
    return DefaultAppContainer(
        noteRepository = SqlDelightNoteRepository(driver),
        wikiRepository = SqlDelightWikiRepository(driver),
        topicRepository = SqlDelightTopicRepository(driver),
        settings = AppSettings(),
        cloudTransport = createPlatformCloudTransport(),
        cloudStateStore = SharedPreferencesCloudStateStore(
            context.getSharedPreferences(CLOUD_PREFS_NAME, Context.MODE_PRIVATE)
        )
    )
}

private const val DATABASE_NAME = "plume.db"
private const val CLOUD_PREFS_NAME = "plume_cloud"

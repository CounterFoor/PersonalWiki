package com.personalwiki.di

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.personalwiki.data.InMemoryNoteRepository
import com.personalwiki.domain.NoteRepository
import com.personalwiki.settings.AppSettings

/**
 * 手动依赖注入容器：应用里所有长生命周期对象的唯一装配点。
 *
 * 现阶段只有内存仓库；接入 SQLDelight 或云同步时，替换 [DefaultAppContainer] 里的实现即可，
 * 上层 Composable 与用例代码不需要改。
 */
interface AppContainer {
    val noteRepository: NoteRepository
    val settings: AppSettings
}

class DefaultAppContainer : AppContainer {
    override val noteRepository: NoteRepository = InMemoryNoteRepository()
    override val settings: AppSettings = AppSettings()
}

/** 组合内获取容器；Android 上 [remember] 的生命周期跟随 Activity。 */
@Composable
fun rememberAppContainer(): AppContainer = remember { DefaultAppContainer() }

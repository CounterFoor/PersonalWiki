package com.personalwiki.di

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.personalwiki.data.InMemoryNoteRepository
import com.personalwiki.domain.NoteRepository
import com.personalwiki.settings.AppSettings
import com.personalwiki.wiki.InMemoryWikiRepository
import com.personalwiki.wiki.WikiRepository

/**
 * 手动依赖注入容器：应用里所有长生命周期对象的唯一装配点。
 *
 * 仓库实现由平台入口决定：Android / iOS / Desktop 传各自的 SQLDelight 实现，
 * Compose 预览与鸿蒙（SQLDelight 无 ohos 产物）继续用内存实现。
 */
interface AppContainer {
    val noteRepository: NoteRepository
    val wikiRepository: WikiRepository
    val settings: AppSettings
}

class DefaultAppContainer(
    override val noteRepository: NoteRepository = InMemoryNoteRepository(),
    override val wikiRepository: WikiRepository = InMemoryWikiRepository(),
    override val settings: AppSettings = AppSettings()
) : AppContainer

/** 组合内获取容器；平台入口通过 [App] 参数传入带持久化的容器。 */
@Composable
fun rememberAppContainer(): AppContainer = remember { DefaultAppContainer() }

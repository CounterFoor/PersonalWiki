package com.personalwiki.di

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.personalwiki.data.InMemoryNoteRepository
import com.personalwiki.data.InMemoryTopicRepository
import com.personalwiki.domain.NoteRepository
import com.personalwiki.domain.TopicRepository
import com.personalwiki.platform.AccountService
import com.personalwiki.platform.NoopShareService
import com.personalwiki.platform.ShareService
import com.personalwiki.platform.UnavailableAccountService
import com.personalwiki.settings.AppSettings
import com.personalwiki.wiki.InMemoryWikiRepository
import com.personalwiki.wiki.WikiRepository

/**
 * 手动依赖注入容器：应用里所有长生命周期对象的唯一装配点。
 *
 * 仓库实现由平台入口决定：Android / iOS / Desktop 传各自的 SQLDelight 实现，
 * Compose 预览与鸿蒙传各自的实现（鸿蒙用沙箱文件 + Share Kit / 华为账号）。
 */
interface AppContainer {
    val noteRepository: NoteRepository
    val wikiRepository: WikiRepository
    val topicRepository: TopicRepository
    val settings: AppSettings

    /** 系统分享；未接入的平台是空实现。 */
    val shareService: ShareService

    /** 账号；未接入的平台返回 [com.personalwiki.platform.AccountState.Unavailable]。 */
    val accountService: AccountService
}

class DefaultAppContainer(
    override val noteRepository: NoteRepository = InMemoryNoteRepository(),
    override val wikiRepository: WikiRepository = InMemoryWikiRepository(),
    override val topicRepository: TopicRepository = InMemoryTopicRepository(),
    override val settings: AppSettings = AppSettings(),
    override val shareService: ShareService = NoopShareService,
    override val accountService: AccountService = UnavailableAccountService()
) : AppContainer

/** 组合内获取容器；平台入口通过 [App] 参数传入带持久化的容器。 */
@Composable
fun rememberAppContainer(): AppContainer = remember { DefaultAppContainer() }

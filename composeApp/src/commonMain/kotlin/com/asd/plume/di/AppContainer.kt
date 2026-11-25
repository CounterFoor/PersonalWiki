package com.asd.plume.di

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.asd.plume.data.InMemoryNoteRepository
import com.asd.plume.data.InMemoryTopicRepository
import com.asd.plume.domain.NoteRepository
import com.asd.plume.domain.TopicRepository
import com.asd.plume.platform.AccountService
import com.asd.plume.platform.NoopShareService
import com.asd.plume.platform.ShareService
import com.asd.plume.platform.UnavailableAccountService
import com.asd.plume.settings.AppSettings
import com.asd.plume.wiki.InMemoryWikiRepository
import com.asd.plume.wiki.WikiRepository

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

    /** 账号；未接入的平台返回 [com.asd.plume.platform.AccountState.Unavailable]。 */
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

package com.asd.plume.di

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.asd.plume.cloud.CloudStateStore
import com.asd.plume.cloud.CloudSyncService
import com.asd.plume.cloud.CloudTransport
import com.asd.plume.cloud.InMemoryCloudStateStore
import com.asd.plume.cloud.UnavailableCloudTransport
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

    /** 云同步；默认实现只有内存仓库 + 不可用传输，不产生任何网络请求。 */
    val cloudSync: CloudSyncService
}

/**
 * 默认容器：仓库、传输和状态存储都可以注入。
 *
 * 暴露给 UI 的 [noteRepository] / [wikiRepository] / [topicRepository] 是
 * [cloudSync] 包装后的实例，任何写操作都会在本地落库后顺带标记脏记录；
 * 传给 [CloudSyncService] 的则是未包装的原始仓库，避免同步回写时再次标记脏。
 */
class DefaultAppContainer(
    noteRepository: NoteRepository = InMemoryNoteRepository(),
    wikiRepository: WikiRepository = InMemoryWikiRepository(),
    topicRepository: TopicRepository = InMemoryTopicRepository(),
    override val settings: AppSettings = AppSettings(),
    override val shareService: ShareService = NoopShareService,
    override val accountService: AccountService = UnavailableAccountService(),
    cloudTransport: CloudTransport = UnavailableCloudTransport,
    cloudStateStore: CloudStateStore = InMemoryCloudStateStore()
) : AppContainer {

    override val cloudSync: CloudSyncService = CloudSyncService(
        notes = noteRepository,
        wiki = wikiRepository,
        topics = topicRepository,
        transport = cloudTransport,
        stateStore = cloudStateStore
    )

    override val noteRepository: NoteRepository = cloudSync.wrapNotes(noteRepository)

    override val wikiRepository: WikiRepository = cloudSync.wrapWiki(wikiRepository)

    override val topicRepository: TopicRepository = cloudSync.wrapTopics(topicRepository)

    init {
        // 启动时读一次持久化的会话/游标/脏记录；失败或为空时保持 SignedOut，不阻塞本地使用。
        cloudSync.restore()
    }
}

/** 组合内获取容器；平台入口通过 [App] 参数传入带持久化的容器。 */
@Composable
fun rememberAppContainer(): AppContainer = remember { DefaultAppContainer() }

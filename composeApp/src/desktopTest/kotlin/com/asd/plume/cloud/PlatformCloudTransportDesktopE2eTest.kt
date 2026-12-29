package com.asd.plume.cloud

import com.asd.plume.data.InMemoryNoteRepository
import com.asd.plume.data.InMemoryTopicRepository
import com.asd.plume.domain.Note
import com.asd.plume.wiki.InMemoryWikiRepository
import com.asd.plume.wiki.SourceDocument
import com.asd.plume.wiki.WikiPage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 桌面端端到端回归：真实的 [CloudSyncService] + [createPlatformCloudTransport]（HttpURLConnection）
 * + [FileCloudStateStore] 对着真实启动的 Node 云服务（server/src/main.mjs）跑一遍
 * 注册 → 推送 → 另一设备登录拉取 → 冲突（服务端胜出）→ 墓碑删除 → 状态持久化 → 退出登录。
 *
 * 机器上没有 node 时直接跳过（不失败），这样纯 Kotlin 环境仍可构建。
 */
class PlatformCloudTransportDesktopE2eTest {

    private class ServerProcess(val process: Process, val baseUrl: String)

    private fun findRepoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            if (File(dir, "server/src/main.mjs").isFile) return dir
            dir = dir.parentFile
        }
        error("找不到仓库根目录（server/src/main.mjs）")
    }

    private fun startServer(repoRoot: File, dataDir: File): ServerProcess? {
        val node = listOf("node", "node.exe").firstOrNull { candidate ->
            try {
                val probe = ProcessBuilder(candidate, "--version")
                    .redirectErrorStream(true)
                    .start()
                probe.waitFor(5, TimeUnit.SECONDS)
                probe.exitValue() == 0
            } catch (_: Exception) {
                false
            }
        } ?: return null

        val dbPath = File(dataDir, "e2e-cloud.db")
        val builder = ProcessBuilder(node, File(repoRoot, "server/src/main.mjs").absolutePath)
            .directory(repoRoot)
            .redirectErrorStream(true)
        builder.environment()["PLUME_CLOUD_HOST"] = "127.0.0.1"
        builder.environment()["PLUME_CLOUD_PORT"] = "0"
        builder.environment()["PLUME_CLOUD_DB"] = dbPath.absolutePath
        val process = builder.start()
        val reader = BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8))

        var baseUrl: String? = null
        val deadline = System.currentTimeMillis() + 15_000
        while (baseUrl == null && System.currentTimeMillis() < deadline) {
            val line = reader.readLine() ?: break
            val match = Regex("""listening on (http://[^\s]+)""").find(line)
            if (match != null) baseUrl = match.groupValues[1]
        }
        // 读走后续进程输出，避免管道缓冲被写满而阻塞服务端。
        thread(isDaemon = true) {
            try {
                while (reader.readLine() != null) Unit
            } catch (_: Exception) {
                // 进程被销毁时流关闭，正常结束。
            }
        }
        if (baseUrl == null) {
            process.destroyForcibly()
            error("云服务未能启动")
        }
        return ServerProcess(process, baseUrl)
    }

    private fun stopServer(server: ServerProcess) {
        server.process.destroy()
        if (!server.process.waitFor(5, TimeUnit.SECONDS)) {
            server.process.destroyForcibly()
            server.process.waitFor(5, TimeUnit.SECONDS)
        }
    }

    @Test
    fun desktopClientSyncsWithRealNodeServerEndToEnd() = runTest {
        val repoRoot = findRepoRoot()
        val dataDir = Files.createTempDirectory("plume-cloud-e2e").toFile()
        val server = startServer(repoRoot, dataDir)
        if (server == null) {
            println("[e2e] 未找到 node，跳过真实云服务联调")
            dataDir.deleteRecursively()
            return@runTest
        }
        try {
            val baseUrl = server.baseUrl
            val serverUrl = baseUrl.trimEnd('/')

            // ---- 设备 A：注册，登录后写入四类本地数据并推送 ----
            val notesA = InMemoryNoteRepository(emptyList())
            val wikiA = InMemoryWikiRepository(emptyList(), emptyList())
            val topicsA = InMemoryTopicRepository(emptyList())
            val stateFileA = File(dataDir, "device-a.json")
            val serviceA = CloudSyncService(
                notesA, wikiA, topicsA,
                createPlatformCloudTransport(),
                FileCloudStateStore(stateFileA),
            )
            val wrappedNotesA = serviceA.wrapNotes(notesA)
            val wrappedWikiA = serviceA.wrapWiki(wikiA)
            val wrappedTopicsA = serviceA.wrapTopics(topicsA)

            val register = serviceA.register(serverUrl, "e2e-alice", "cloud-e2e-pass-1")
            assertTrue(register.ok, "注册应成功: ${register.message}")
            assertIs<CloudSyncState.Synced>(serviceA.state.value)
            assertTrue(stateFileA.isFile, "状态文件应已写入磁盘")

            val t0 = System.currentTimeMillis() - 60_000L
            val topicA = wrappedTopicsA.ensure("算法", "端到端测试网络")
            val noteA = Note(
                id = "e2e-note-1",
                title = "云同步端到端",
                content = "第一行\n第二行 with emoji 🚀 and 中文",
                updatedAt = t0,
                tags = listOf("同步", "e2e"),
            )
            wrappedNotesA.upsert(noteA)
            val pageA = WikiPage(
                path = "concepts/cloud-sync.md",
                title = "云同步",
                description = "端到端测试页面",
                date = "2026-12-29",
                tags = listOf("wiki"),
                body = "正文 **加粗**\n\n[[concepts/cloud-sync]]",
                updatedAt = t0 + 1,
                hasFrontmatter = true,
                topicId = topicA.id,
            )
            wrappedWikiA.upsertPage(pageA)
            val sourceA = SourceDocument(
                id = "e2e-src-1",
                filename = "e2e-paper.pdf",
                fileType = "pdf",
                pageCount = 3,
                content = "source content",
                annotationsText = "高亮批注",
                tags = listOf("paper"),
                updatedAt = t0 + 2,
            )
            wrappedWikiA.upsertSource(sourceA)

            val syncA = serviceA.syncNow()
            assertTrue(syncA.ok, "设备 A 推送应成功: ${syncA.message}")
            assertEquals(4, syncA.pushed, "应推送 4 条记录（note/page/source/topic）: ${syncA.message}")

            // ---- 设备 B：登录同一账号，拉取全部数据 ----
            val notesB = InMemoryNoteRepository(emptyList())
            val wikiB = InMemoryWikiRepository(emptyList(), emptyList())
            val topicsB = InMemoryTopicRepository(emptyList())
            val serviceB = CloudSyncService(
                notesB, wikiB, topicsB,
                createPlatformCloudTransport(),
                FileCloudStateStore(File(dataDir, "device-b.json")),
            )
            val wrappedNotesB = serviceB.wrapNotes(notesB)
            val wrappedWikiB = serviceB.wrapWiki(wikiB)

            val loginB = serviceB.login(serverUrl, "e2e-alice", "cloud-e2e-pass-1")
            assertTrue(loginB.ok, "设备 B 登录应成功: ${loginB.message}")
            assertEquals(4, loginB.pulled, "设备 B 应拉取 4 条记录: ${loginB.message}")

            val pulledNote = notesB.observeNotes().first().single { it.id == "e2e-note-1" }
            assertEquals(noteA, pulledNote, "笔记应逐字段一致")
            val pulledPage = wikiB.observePages().value.single { it.path == "concepts/cloud-sync.md" }
            assertEquals(pageA, pulledPage, "Wiki 页面应逐字段一致")
            val pulledSource = wikiB.observeSources().value.single { it.id == "e2e-src-1" }
            assertEquals(sourceA, pulledSource, "来源文档应逐字段一致")
            val pulledTopic = topicsB.observeTopics().first().single { it.id == topicA.id }
            assertEquals("算法", pulledTopic.name)
            assertEquals("端到端测试网络", pulledTopic.description)

            // ---- 冲突：设备 B 用更新的时间戳修改，设备 A 用旧时间戳修改 ----
            val editTimeB = System.currentTimeMillis()
            val newerFromB = pulledNote.copy(content = "设备 B 的新内容", updatedAt = editTimeB)
            wrappedNotesB.upsert(newerFromB)
            val pushB = serviceB.syncNow()
            assertTrue(pushB.ok, "设备 B 推送应成功: ${pushB.message}")
            assertEquals(1, pushB.pushed)

            val olderFromA = noteA.copy(content = "设备 A 的旧内容", updatedAt = t0 + 5)
            wrappedNotesA.upsert(olderFromA)
            val conflictA = serviceA.syncNow()
            assertTrue(conflictA.ok, "设备 A 同步应成功: ${conflictA.message}")
            assertEquals(1, conflictA.conflicts, "设备 A 应遇到 1 条冲突: ${conflictA.message}")
            val afterConflict = notesA.observeNotes().first().single { it.id == "e2e-note-1" }
            assertEquals("设备 B 的新内容", afterConflict.content, "冲突后本地应采用服务端（较新）版本")
            assertEquals(editTimeB, afterConflict.updatedAt)

            // ---- 墓碑：设备 B 删除，设备 A 拉到后本地也删除 ----
            wrappedNotesB.delete("e2e-note-1")
            val deleteB = serviceB.syncNow()
            assertTrue(deleteB.ok, "设备 B 删除推送应成功: ${deleteB.message}")
            assertEquals(0, deleteB.conflicts, "删除墓碑时间戳应新于服务端版本，不应被判冲突: ${deleteB.message}")
            val pullA = serviceA.syncNow()
            assertTrue(pullA.ok, "设备 A 拉取删除应成功: ${pullA.message}")
            assertNull(
                notesA.observeNotes().first().firstOrNull { it.id == "e2e-note-1" },
                "设备 A 应收到墓碑并删除本地笔记",
            )

            // ---- 状态持久化：同一份状态文件新建服务，登录态与游标恢复 ----
            val beforeRestart = serviceA.state.value as CloudSyncState.Synced
            val restarted = CloudSyncService(
                InMemoryNoteRepository(emptyList()),
                InMemoryWikiRepository(emptyList(), emptyList()),
                InMemoryTopicRepository(emptyList()),
                createPlatformCloudTransport(),
                FileCloudStateStore(stateFileA),
            )
            val restored = restarted.state.value
            assertIs<CloudSyncState.Synced>(restored)
            assertEquals(beforeRestart.username, restored.username)
            assertEquals(beforeRestart.serverUrl, restored.serverUrl)
            // 续传仍可用：用恢复后的服务立即同步应成功。
            val resumed = restarted.syncNow()
            assertTrue(resumed.ok, "恢复登录态后同步应成功: ${resumed.message}")

            // ---- 退出登录 ----
            val logout = serviceA.logout()
            assertTrue(logout.ok)
            assertIs<CloudSyncState.SignedOut>(serviceA.state.value)
            val afterLogout = serviceA.syncNow()
            assertTrue(!afterLogout.ok, "退出后同步应失败")
            assertNotNull(afterLogout.message)
        } finally {
            stopServer(server)
            dataDir.deleteRecursively()
        }
    }
}

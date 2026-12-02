package com.asd.plume.shell

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 单实例协调（design D11–D14）。
 *
 * 用临时数据目录跑真实的 FileLock + 回环 ServerSocket：
 * 同一 JVM 内第二次 tryLock 会抛 OverlappingFileLockException，正好等价于「另一个进程持有锁」，
 * 所以「第二实例」的行为可以在这里完整验证，不需要真的启两个进程。
 */
class SingleInstanceTest {

    private lateinit var dataDir: File
    private var primary: SingleInstance? = null

    @BeforeTest
    fun setUp() {
        dataDir = Files.createTempDirectory("plume-single-instance").toFile()
    }

    @AfterTest
    fun tearDown() {
        primary?.close()
        primary = null
        dataDir.deleteRecursively()
    }

    private fun acquire(
        paths: Array<String> = emptyArray(),
        appVersion: String = "1.0.0",
        session: String = "Console"
    ): AcquireResult = SingleInstance.acquireOrForward(
        args = DesktopArgs.parse(paths),
        dataDir = dataDir,
        appVersion = appVersion,
        session = session
    )

    private fun readInfo(): ControlProtocol.InstanceInfo? =
        ControlProtocol.decodeInstance(File(dataDir, SingleInstance.INFO_FILE_NAME).readText())

    @Test
    fun firstInstancePublishesInstanceFile() {
        val result = acquire()
        assertIs<AcquireResult.Primary>(result)
        primary = result.instance

        assertTrue(result.instance.port > 0)
        assertTrue(result.instance.token.isNotBlank())
        val info = assertNotNull(readInfo())
        assertEquals(result.instance.port, info.port)
        assertEquals(result.instance.token, info.token)
        assertTrue(info.pid > 0)
        assertEquals("Console", info.session)
        assertEquals("1.0.0", info.appVersion)
        assertTrue(File(dataDir, SingleInstance.LOCK_FILE_NAME).exists())
    }

    @Test
    fun secondInstanceForwardsOpenRequestToFirst() {
        val first = acquire() as AcquireResult.Primary
        primary = first.instance
        var handled: ControlProtocol.Request? = null
        first.instance.setHandler { request ->
            handled = request
            ControlProtocol.Response(ok = true, opened = request.paths.size)
        }

        val second = acquire(paths = arrayOf("C:\\Users\\me\\notes\\想法.md"))
        assertIs<AcquireResult.Forwarded>(second)
        assertTrue(second.response.ok)
        assertEquals(1, second.response.opened)
        assertEquals(ControlProtocol.Op.OPEN, handled?.op)
        assertEquals(listOf("C:\\Users\\me\\notes\\想法.md"), handled?.paths)
    }

    @Test
    fun secondInstanceWithoutArgumentsJustFocuses() {
        val first = acquire() as AcquireResult.Primary
        primary = first.instance
        var handled: ControlProtocol.Request? = null
        first.instance.setHandler { request ->
            handled = request
            ControlProtocol.Response(ok = true)
        }

        val second = acquire()
        assertIs<AcquireResult.Forwarded>(second)
        assertEquals(ControlProtocol.Op.FOCUS, handled?.op)
    }

    @Test
    fun wrongTokenIsRejectedByServer() {
        val first = acquire() as AcquireResult.Primary
        primary = first.instance
        first.instance.setHandler { ControlProtocol.Response(ok = true) }

        val info = assertNotNull(readInfo())
        val response = SingleInstance.sendOnce(
            info,
            ControlProtocol.Request(token = "not-the-token", op = ControlProtocol.Op.FOCUS)
        )
        assertNotNull(response)
        assertFalse(response.ok)
        assertEquals(ControlProtocol.REASON_TOKEN, response.reason)
    }

    @Test
    fun differentSessionBlocksInsteadOfForwarding() {
        val first = acquire() as AcquireResult.Primary
        primary = first.instance

        val second = acquire(session = "RDP-Tcp#3")
        assertIs<AcquireResult.Blocked>(second)
        assertEquals(BlockedReason.SESSION_MISMATCH, second.reason)
    }

    @Test
    fun differentAppVersionBlocksInsteadOfForwarding() {
        val first = acquire() as AcquireResult.Primary
        primary = first.instance

        val second = acquire(appVersion = "2.0.0")
        assertIs<AcquireResult.Blocked>(second)
        assertEquals(BlockedReason.VERSION_MISMATCH, second.reason)
        assertEquals(first.instance.token, second.info?.token)
    }

    @Test
    fun closeReleasesLockAndRemovesInstanceFile() {
        val first = acquire() as AcquireResult.Primary
        first.instance.close()

        assertFalse(File(dataDir, SingleInstance.INFO_FILE_NAME).exists(), "退出后不应留下 instance.json")
        // instance.lock 文件本身可以保留（删除有竞态），但锁必须已释放
        assertTrue(File(dataDir, SingleInstance.LOCK_FILE_NAME).exists())

        val again = acquire()
        assertIs<AcquireResult.Primary>(again)
        primary = again.instance
        assertTrue(again.instance.port > 0)
    }

    @Test
    fun hintForHangContainsPidAndDataDir() {
        val first = acquire() as AcquireResult.Primary
        primary = first.instance
        val info = assertNotNull(readInfo())

        val hint = SingleInstance.hintForHang(info, dataDir)
        assertTrue(hint.contains(info.pid.toString()), "提示里要有 PID：$hint")
        assertTrue(hint.contains(dataDir.absolutePath), "提示里要有数据目录：$hint")
    }
}

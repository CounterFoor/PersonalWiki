package com.asd.plume.shell

import com.asd.plume.platform.DesktopPaths
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** 拿不到单实例锁时给用户看的原因（design D13 的四种情况）。 */
enum class BlockedReason {
    /** 锁被持有但 `instance.json` 还没出现 / 刚写：对方正在启动，稍等即可。 */
    STARTING,

    /** 锁被持有、端口连不上且启动已久：对方无响应，需要用户决定（重试/结束它/取消）。 */
    UNRESPONSIVE,

    /** 运行中的实例协议版本不同，可能升级后旧进程还在。 */
    VERSION_MISMATCH,

    /** 不同 Windows 会话（D14）：不转发，提示用户。 */
    SESSION_MISMATCH,

    /** 锁文件/数据目录/端口本身出错。 */
    LOCK_ERROR
}

sealed interface AcquireResult {
    /** 本进程是主实例，`instance` 负责受理后续请求。 */
    class Primary internal constructor(val instance: SingleInstance) : AcquireResult

    /** 请求已转交给主实例，本进程应立刻退出。 */
    data class Forwarded(val response: ControlProtocol.Response) : AcquireResult

    /** 不能启动，也不能转发；[detail] 是给日志/对话框用的技术细节。 */
    data class Blocked(
        val reason: BlockedReason,
        val info: ControlProtocol.InstanceInfo? = null,
        val detail: String = ""
    ) : AcquireResult
}

/**
 * 单实例运行时（design D11–D14）。
 *
 * - 互斥：数据目录下 `instance.lock` 的 [FileChannel.tryLock]；
 * - 发现：`instance.json`（原子写）给出端口 + 一次性 token；
 * - 转发：回环 TCP 上的一行 JSON（[ControlProtocol]）；
 * - 自愈：持锁进程崩溃 → OS 释放锁 → 下一次 `tryLock` 成功即成为主实例，**不夺锁、不杀进程**。
 *
 * 所有路径都由 [dataDir] 注入，测试可在临时目录里完整跑两实例流程。
 */
class SingleInstance private constructor(
    val dataDir: File,
    private val lockChannel: FileChannel,
    private val lock: FileLock,
    private val server: ServerSocket,
    val token: String,
    val port: Int
) : Closeable {

    private val closed = AtomicBoolean(false)

    @Volatile
    private var handler: ((ControlProtocol.Request) -> ControlProtocol.Response)? = null

    @Volatile
    private var info: ControlProtocol.InstanceInfo? = null

    /** 主实例登记请求处理器；处理器会在 accept 线程上被调用，必须自己切回 UI 线程。 */
    fun setHandler(newHandler: (ControlProtocol.Request) -> ControlProtocol.Response) {
        handler = newHandler
    }

    /** 关闭：先删自己写的 `instance.json`，再释放锁（顺序反了会让别人读到死端口）。 */
    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        server.closeQuietly()
        val mine = info
        if (mine != null) {
            val current = readInfo(dataDir)
            if (current == null || current.token == mine.token) {
                File(dataDir, INFO_FILE_NAME).delete()
            }
        }
        runCatching { lock.release() }
        runCatching { lockChannel.close() }
    }

    private fun startServing() {
        thread(isDaemon = true, name = "plume-single-instance") {
            while (!closed.get() && !server.isClosed) {
                val socket = try {
                    server.accept()
                } catch (e: IOException) {
                    break
                }
                try {
                    handleConnection(socket)
                } catch (e: IOException) {
                    // 单个坏连接不影响服务
                } finally {
                    socket.closeQuietly()
                }
            }
        }
    }

    private fun handleConnection(socket: Socket) {
        socket.soTimeout = READ_TIMEOUT_MS
        val line = readLine(socket) ?: return
        val request = when (val decoded = ControlProtocol.decodeRequest(line)) {
            is ControlProtocol.Decoded.Ok -> decoded.value
            is ControlProtocol.Decoded.Invalid -> {
                respond(socket, ControlProtocol.Response(ok = false, reason = "bad-" + decoded.reason))
                return
            }
        }
        if (request.token != token) {
            respond(socket, ControlProtocol.Response(ok = false, reason = "token"))
            return
        }
        val response = handler?.invoke(request) ?: ControlProtocol.Response(ok = false, reason = "not-ready")
        respond(socket, response)
    }

    private fun respond(socket: Socket, response: ControlProtocol.Response) {
        runCatching {
            val out = socket.getOutputStream()
            out.write((ControlProtocol.encodeResponse(response) + "\n").toByteArray(StandardCharsets.UTF_8))
            out.flush()
        }
    }

    companion object {
        const val LOCK_FILE_NAME = "instance.lock"
        const val INFO_FILE_NAME = "instance.json"

        /** 启动中轮询间隔与总时长（D13：100ms × 最多 2s）。 */
        const val STARTUP_POLL_INTERVAL_MS = 100L
        const val STARTUP_POLL_TIMEOUT_MS = 2_000L

        /** 超过这个年龄还连不上，就归类为「无响应」而不是「正在启动」。 */
        const val STARTUP_GRACE_MS = 10_000L

        const val CONNECT_TIMEOUT_MS = 400
        const val CONNECT_ATTEMPTS = 2
        const val READ_TIMEOUT_MS = 800

        private const val LOOPBACK = "127.0.0.1"

        /**
         * 启动入口：要么成为主实例，要么把 [args] 里的意图转发出去。
         *
         * 注意：这是**阻塞**调用，最坏情况约 2 秒（轮询启动中的实例）；必须在建窗口前调用，
         * 但不要在 UI 线程上调用。
         */
        fun acquireOrForward(
            args: DesktopArgs.Parsed,
            dataDir: File = DesktopPaths.dataDir(),
            appVersion: String = "",
            session: String = sessionName()
        ): AcquireResult {
            if (!dataDir.isDirectory && !dataDir.mkdirs()) {
                return AcquireResult.Blocked(
                    BlockedReason.LOCK_ERROR,
                    detail = "无法创建数据目录：$dataDir"
                )
            }
            val deadline = System.nanoTime() + STARTUP_POLL_TIMEOUT_MS * 1_000_000L
            while (true) {
                when (val outcome = tryLock(dataDir)) {
                    is LockOutcome.Acquired -> return becomePrimary(outcome, dataDir, appVersion, session)
                    LockOutcome.Held -> {
                        val info = readInfo(dataDir)
                        if (info == null) {
                            if (System.nanoTime() >= deadline) {
                                return AcquireResult.Blocked(
                                    BlockedReason.STARTING,
                                    detail = "另一个羽记实例持有锁，但还没有公布控制端口"
                                )
                            }
                            sleep(STARTUP_POLL_INTERVAL_MS)
                            continue
                        }
                        if (info.version != ControlProtocol.VERSION) {
                            return AcquireResult.Blocked(BlockedReason.VERSION_MISMATCH, info)
                        }
                        // 协议版本一致但应用版本不同：两版的数据结构可能已分叉，
                        // 转发过去等于让旧进程写新库，宁可提示用户先退出旧版。
                        if (info.appVersion.isNotBlank() && appVersion.isNotBlank() &&
                            info.appVersion != appVersion
                        ) {
                            return AcquireResult.Blocked(BlockedReason.VERSION_MISMATCH, info)
                        }
                        if (info.session.isNotBlank() && session.isNotBlank() && info.session != session) {
                            return AcquireResult.Blocked(BlockedReason.SESSION_MISMATCH, info)
                        }
                        when (val sent = send(info, buildRequest(args))) {
                            is SendResult.Ok -> return AcquireResult.Forwarded(sent.response)
                            is SendResult.Failed -> {
                                if (System.nanoTime() < deadline) {
                                    sleep(STARTUP_POLL_INTERVAL_MS)
                                    continue
                                }
                                val age = if (info.startedAt > 0) {
                                    System.currentTimeMillis() - info.startedAt
                                } else {
                                    Long.MAX_VALUE
                                }
                                val reason = if (age in 0..STARTUP_GRACE_MS) {
                                    BlockedReason.STARTING
                                } else {
                                    BlockedReason.UNRESPONSIVE
                                }
                                return AcquireResult.Blocked(reason, info, sent.detail)
                            }
                        }
                    }

                    is LockOutcome.Error -> return AcquireResult.Blocked(
                        BlockedReason.LOCK_ERROR,
                        detail = outcome.message
                    )
                }
            }
        }

        /**
         * 发送一次请求（供启动转发与诊断复用）。返回 null 表示实例无响应/响应不可解析。
         * 测试里也直接用它验证 token 校验。
         *
         * [timeoutMillis] 是等响应的时间：`--associate` 要在首实例里跑完 6 条 reg.exe 与两次
         * 备份导出，默认 800ms 不够，CLI 会传 20s；启动转发保持默认值，绝不拖慢双击。
         */
        fun sendOnce(
            info: ControlProtocol.InstanceInfo,
            request: ControlProtocol.Request,
            timeoutMillis: Long = READ_TIMEOUT_MS.toLong()
        ): ControlProtocol.Response? {
            val attempts = 1
            var result: SendResult? = null
            repeat(attempts) {
                when (val sent = send(info, request, timeoutMillis)) {
                    is SendResult.Ok -> return sent.response
                    is SendResult.Failed -> result = sent
                }
            }
            return null
        }

        /** 读取「当前实例」的公布信息；没有或损坏都返回 null（不抛异常）。 */
        fun readInstanceInfo(dataDir: File): ControlProtocol.InstanceInfo? = readInfo(dataDir)

        /** 无响应实例的可操作提示：PID + 数据目录，用户能自己去任务管理器结束它。 */
        fun hintForHang(info: ControlProtocol.InstanceInfo, dataDir: File): String = buildString {
            append("PID ").append(if (info.pid > 0) info.pid.toString() else "未知")
            append("；数据目录：").append(File(dataDir, LOCK_FILE_NAME).parentFile?.absolutePath ?: dataDir.absolutePath)
        }

        internal fun sessionName(env: Map<String, String> = System.getenv()): String =
            env["SESSIONNAME"].orEmpty()

        private fun buildRequest(args: DesktopArgs.Parsed): ControlProtocol.Request = when {
            args.paths.isNotEmpty() -> ControlProtocol.Request(token = "", op = ControlProtocol.Op.OPEN, paths = args.paths)
            args.associate -> ControlProtocol.Request(token = "", op = ControlProtocol.Op.ASSOCIATE)
            args.unassociate -> ControlProtocol.Request(token = "", op = ControlProtocol.Op.UNASSOCIATE)
            else -> ControlProtocol.Request(token = "", op = ControlProtocol.Op.FOCUS)
        }

        private fun becomePrimary(
            outcome: LockOutcome.Acquired,
            dataDir: File,
            appVersion: String,
            session: String
        ): AcquireResult {
            val token = generateToken()
            val server = try {
                ServerSocket(0, 8, InetAddress.getByName(LOOPBACK))
            } catch (e: IOException) {
                runCatching { outcome.lock.release() }
                outcome.channel.closeQuietly()
                return AcquireResult.Blocked(
                    BlockedReason.LOCK_ERROR,
                    detail = "无法监听本地控制端口：${e.message}"
                )
            }
            val port = server.localPort
            val info = ControlProtocol.InstanceInfo(
                version = ControlProtocol.VERSION,
                port = port,
                token = token,
                pid = ProcessHandle.current().pid(),
                startedAt = System.currentTimeMillis(),
                session = session,
                appVersion = appVersion
            )
            val instance = SingleInstance(dataDir, outcome.channel, outcome.lock, server, token, port).also {
                it.info = info
            }
            return try {
                writeInfoAtomic(info, dataDir)
                instance.startServing()
                AcquireResult.Primary(instance)
            } catch (e: IOException) {
                instance.close()
                AcquireResult.Blocked(
                    BlockedReason.LOCK_ERROR,
                    detail = "无法写入 $INFO_FILE_NAME：${e.message}"
                )
            }
        }

        private fun generateToken(): String {
            val bytes = ByteArray(32)
            SecureRandom().nextBytes(bytes)
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }

        private fun writeInfoAtomic(info: ControlProtocol.InstanceInfo, dataDir: File) {
            val target = File(dataDir, INFO_FILE_NAME)
            val temp = File(dataDir, "$INFO_FILE_NAME.tmp")
            temp.writeText(ControlProtocol.encodeInstance(info) + "\n", StandardCharsets.UTF_8)
            try {
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (e: AtomicMoveNotSupportedException) {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        }

        private fun readInfo(dataDir: File): ControlProtocol.InstanceInfo? {
            val file = File(dataDir, INFO_FILE_NAME)
            if (!file.isFile || file.length() > ControlProtocol.MAX_LINE_BYTES) return null
            return runCatching {
                val text = file.readText(StandardCharsets.UTF_8)
                ControlProtocol.decodeInstance(text.lineSequence().firstOrNull()?.trim().orEmpty())
            }.getOrNull()
        }

        private sealed interface LockOutcome {
            class Acquired(val channel: FileChannel, val lock: FileLock) : LockOutcome
            object Held : LockOutcome
            data class Error(val message: String) : LockOutcome
        }

        private fun tryLock(dataDir: File): LockOutcome {
            val lockFile = File(dataDir, LOCK_FILE_NAME)
            var channel: FileChannel? = null
            return try {
                channel = RandomAccessFile(lockFile, "rw").channel
                val acquired = try {
                    channel.tryLock()
                } catch (e: OverlappingFileLockException) {
                    null
                }
                if (acquired == null) {
                    channel.closeQuietly()
                    LockOutcome.Held
                } else {
                    LockOutcome.Acquired(channel, acquired)
                }
            } catch (e: IOException) {
                channel?.closeQuietly()
                LockOutcome.Error("无法锁定 ${lockFile.absolutePath}：${e.message}")
            }
        }

        private sealed interface SendResult {
            data class Ok(val response: ControlProtocol.Response) : SendResult
            data class Failed(val detail: String) : SendResult
        }

        private fun send(
            info: ControlProtocol.InstanceInfo,
            request: ControlProtocol.Request,
            timeoutMillis: Long = READ_TIMEOUT_MS.toLong()
        ): SendResult {
            val token = request.token.ifEmpty { readTokenFor(info) }
            var last = ""
            repeat(CONNECT_ATTEMPTS) {
                try {
                    Socket().use { socket ->
                        socket.connect(
                            InetSocketAddress(InetAddress.getByName(LOOPBACK), info.port),
                            CONNECT_TIMEOUT_MS
                        )
                        socket.soTimeout = timeoutMillis.toInt()
                        val payload = (ControlProtocol.encodeRequest(request.copy(token = token)) + "\n")
                            .toByteArray(StandardCharsets.UTF_8)
                        val out = socket.getOutputStream()
                        out.write(payload)
                        out.flush()
                        val line = readLine(socket)
                            ?: return SendResult.Failed("实例没有响应")
                        return when (val decoded = ControlProtocol.decodeResponse(line)) {
                            is ControlProtocol.Decoded.Ok -> SendResult.Ok(decoded.value)
                            is ControlProtocol.Decoded.Invalid -> SendResult.Failed("响应不可解析：" + decoded.reason)
                        }
                    }
                } catch (e: IOException) {
                    last = e.message ?: e.javaClass.simpleName
                }
            }
            return SendResult.Failed(last.ifBlank { "连接失败" })
        }

        /**
         * `send()` 收到的请求里 token 由调用方保证；启动转发时我们用 [info].token。
         * 这里留一个兜底，避免 `Request` 忘了带 token 时静默失败。
         */
        private fun readTokenFor(info: ControlProtocol.InstanceInfo): String = info.token

        private fun readLine(socket: Socket): String? {
            val input = socket.getInputStream()
            val buffer = ByteArrayOutputStream(128)
            while (true) {
                val b = input.read()
                if (b == -1) {
                    return if (buffer.size() == 0) null else buffer.toString(StandardCharsets.UTF_8).trimEnd('\r')
                }
                if (b == '\n'.code) {
                    return buffer.toString(StandardCharsets.UTF_8).trimEnd('\r')
                }
                if (buffer.size() >= ControlProtocol.MAX_LINE_BYTES) return null
                buffer.write(b)
            }
        }

        private fun sleep(millis: Long) {
            try {
                Thread.sleep(millis)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
    }
}

private fun ServerSocket.closeQuietly() {
    runCatching { close() }
}

private fun Socket.closeQuietly() {
    runCatching { close() }
}

private fun FileChannel.closeQuietly() {
    runCatching { close() }
}

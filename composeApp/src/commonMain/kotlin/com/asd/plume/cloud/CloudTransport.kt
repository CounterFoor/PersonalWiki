package com.asd.plume.cloud

/**
 * 云端同步的 HTTP 抽象与状态模型（协议 v1，见 docs/cloud-sync-protocol.md §9）。
 *
 * 这些类型是 common（core）与各平台传输层、容器、UI 之间的契约：
 * core 不关心 HTTP 是由什么库实现的，平台只需要实现 [CloudTransport]。
 */

data class CloudHttpRequest(
    val method: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
)

data class CloudHttpResponse(
    val status: Int,
    val body: String,
    val headers: Map<String, String> = emptyMap(),
)

/** 平台 HTTP 传输实现；网络错误请抛 [CloudTransportException]（或任意异常，服务层会兜底）。 */
interface CloudTransport {
    suspend fun send(request: CloudHttpRequest): CloudHttpResponse
}

class CloudTransportException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** 当前平台没有可用的 HTTP 传输时的占位实现。 */
object UnavailableCloudTransport : CloudTransport {
    override suspend fun send(request: CloudHttpRequest): CloudHttpResponse {
        throw CloudTransportException("当前平台暂不支持云端同步")
    }
}

/** 持久化一份不透明 JSON（会话 + 游标 + 脏记录集合），由平台存储实现。 */
interface CloudStateStore {
    fun read(): String?
    fun write(value: String)
    fun clear()
}

/** 内存实现：测试与默认容器使用。 */
class InMemoryCloudStateStore(initial: String? = null) : CloudStateStore {
    private var value: String? = initial

    override fun read(): String? = value

    override fun write(value: String) {
        this.value = value
    }

    override fun clear() {
        value = null
    }
}

enum class CloudRecordKind { Notes, Pages, Sources, Topics }

sealed interface CloudSyncState {
    data object Disabled : CloudSyncState
    data class SignedOut(val serverUrl: String = "") : CloudSyncState
    data class Syncing(val serverUrl: String, val username: String) : CloudSyncState
    data class Synced(val serverUrl: String, val username: String, val lastSyncAt: Long) : CloudSyncState
    data class Failed(val serverUrl: String, val username: String?, val message: String) : CloudSyncState
}

data class CloudSyncResult(
    val ok: Boolean,
    val pushed: Int = 0,
    val pulled: Int = 0,
    val conflicts: Int = 0,
    val message: String = "",
)

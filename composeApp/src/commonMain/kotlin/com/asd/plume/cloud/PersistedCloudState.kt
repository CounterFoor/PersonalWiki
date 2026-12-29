package com.asd.plume.cloud

/**
 * 单条脏记录：[deleted] 为 true 表示本地删除（推送时发 tombstone），
 * [updatedAt] 是本地记录的变更时间（毫秒）。
 */
internal data class CloudDirtyEntry(
    val deleted: Boolean,
    val updatedAt: Long,
)

/**
 * [CloudStateStore] 里持久化的状态（带版本号的 JSON）。
 *
 * 只在 core 内部使用，UI 与平台层只把它当成不透明字符串存取。
 */
internal data class PersistedCloudState(
    val serverUrl: String = "",
    val username: String = "",
    val token: String? = null,
    val cursor: Long = 0L,
    val lastSyncAt: Long = 0L,
    /** 最近一次认证成功的账号键（serverUrl + username），用来区分换账号登录；null 表示从未登录过。 */
    val boundAccount: String? = null,
    val dirty: Map<CloudRecordKind, Map<String, CloudDirtyEntry>> = emptyMap(),
) {

    fun toJson(): String = buildJsonObject {
        put("version", VERSION)
        put("serverUrl", serverUrl)
        put("username", username)
        if (token == null) putNull("token") else put("token", token)
        put("cursor", cursor)
        put("lastSyncAt", lastSyncAt)
        if (boundAccount == null) putNull("boundAccount") else put("boundAccount", boundAccount)
        putObject("dirty") {
            for ((kind, entries) in dirty) {
                if (entries.isEmpty()) continue
                putObject(kind.name) {
                    for ((key, entry) in entries) {
                        putObject(key) {
                            put("deleted", entry.deleted)
                            put("updatedAt", entry.updatedAt)
                        }
                    }
                }
            }
        }
    }.toJsonString()

    companion object {
        const val VERSION = 1

        /** 解析失败抛 [CloudFormatException]；调用方（[CloudSyncService.restore]）负责兜底成未登录状态。 */
        fun parse(text: String): PersistedCloudState {
            val root = Json.parse(text).asObject()
            val version = root.longOrNull("version") ?: VERSION.toLong()
            if (version != VERSION.toLong()) {
                throw CloudFormatException("不支持的云端同步状态版本: $version")
            }
            val dirty = LinkedHashMap<CloudRecordKind, Map<String, CloudDirtyEntry>>()
            root.objOrNull("dirty")?.let { dirtyObj ->
                // kind 名按枚举名匹配；未知 kind 忽略，方便未来版本向前兼容。
                for (kind in CloudRecordKind.entries) {
                    val entriesObj = dirtyObj.objOrNull(kind.name) ?: continue
                    val entries = LinkedHashMap<String, CloudDirtyEntry>()
                    for ((key, rawEntry) in entriesObj.fields) {
                        val entry = rawEntry.asObject()
                        entries[key] = CloudDirtyEntry(
                            deleted = entry.bool("deleted", false),
                            updatedAt = entry.long("updatedAt"),
                        )
                    }
                    if (entries.isNotEmpty()) dirty[kind] = entries
                }
            }
            return PersistedCloudState(
                serverUrl = root.stringOrNull("serverUrl").orEmpty(),
                username = root.stringOrNull("username").orEmpty(),
                token = root.stringOrNull("token")?.takeIf { it.isNotBlank() },
                cursor = root.longOrNull("cursor") ?: 0L,
                lastSyncAt = root.longOrNull("lastSyncAt") ?: 0L,
                boundAccount = root.stringOrNull("boundAccount")?.takeIf { it.isNotBlank() },
                dirty = dirty,
            )
        }
    }
}

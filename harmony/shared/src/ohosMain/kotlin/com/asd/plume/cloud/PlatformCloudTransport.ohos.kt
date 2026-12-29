@file:OptIn(ExperimentalForeignApi::class)

package com.asd.plume.cloud

import com.asd.plume.data.OhosStorage
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fwrite
import platform.posix.mkdir
import platform.posix.remove
import platform.posix.rename

/**
 * 鸿蒙端云同步传输：HTTP 桥接层（NAPI/C++）尚未接入，因此先用 [UnavailableCloudTransport]。
 * 同步面板会把这个错误直接展示给用户；本地同步状态的读写已经就绪，等桥接层接好后只换这一处。
 */
fun createPlatformCloudTransport(): CloudTransport = UnavailableCloudTransport

/**
 * 鸿蒙端同步状态持久化：应用沙箱内的一个 JSON 文本文件。
 *
 * 写入走「临时文件 + rename」；rename 失败时退回直接覆盖，保证不会因为 rename 不可用而丢状态。
 * 父目录由容器创建时传入的路径决定（通常是 [OhosStorage.rootDir]），这里再兜底 mkdir 一次。
 */
class OhosFileCloudStateStore(private val path: String) : CloudStateStore {
    override fun read(): String? {
        val bytes = OhosStorage.readBytes(path) ?: return null
        return bytes.decodeToString()
    }

    override fun write(value: String) {
        ensureParentDir()
        val tmp = "$path.tmp"
        val bytes = value.encodeToByteArray()
        if (!writeAll(tmp, bytes)) {
            remove(tmp)
            return
        }
        if (rename(tmp, path) != 0) {
            writeAll(path, bytes)
            remove(tmp)
        }
    }

    override fun clear() {
        remove(path)
        remove("$path.tmp")
    }

    private fun ensureParentDir() {
        val slash = path.lastIndexOf('/')
        if (slash > 0) {
            mkdir(path.substring(0, slash), 0x1FFu)
        }
    }

    private fun writeAll(target: String, bytes: ByteArray): Boolean {
        val file = fopen(target, "wb") ?: return false
        return try {
            var offset = 0
            while (offset < bytes.size) {
                val start = offset
                val written = bytes.usePinned { pinned ->
                    fwrite(pinned.addressOf(start), 1u, (bytes.size - start).toULong(), file)
                }
                if (written == 0uL) break
                offset += written.toInt()
            }
            offset == bytes.size
        } finally {
            fclose(file)
        }
    }
}

package com.asd.plume.data

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.fwrite
import platform.posix.mkdir

/**
 * 鸿蒙侧的最小文件存储。
 *
 * 为什么不用 SQLDelight：SQLDelight 没有 ohos 产物，而鸿蒙官方关系型数据库
 * （ArkTS 的 `relationalStore`）只能从 ArkTS 调用。为了保持 Compose 侧零胶水代码，
 * 这里用应用沙箱里的纯文本文件落盘——目录由 ArkTS 通过 `setStorageDir` 传入。
 *
 * 格式：一次写一个「记录文件」，记录之间用 U+001D 分隔，字段之间用 U+001E 分隔。
 * 正文里这两个字符会被替换成空格，所以不需要转义与 JSON 依赖。
 */
@OptIn(ExperimentalForeignApi::class)
object OhosStorage {

    private var baseDir: String = ""

    val isReady: Boolean get() = baseDir.isNotEmpty()

    fun configure(dir: String) {
        baseDir = dir.trim().trimEnd('/')
    }

    fun ensureDir() {
        if (baseDir.isNotEmpty()) mkdir(baseDir, 0x1FFu)
    }

    /** 沙箱根目录；未配置时为空串。 */
    val rootDir: String get() = baseDir

    /** 确保并返回子目录的绝对路径；未配置根目录时返回 null。 */
    fun ensureSubDir(name: String): String? {
        if (baseDir.isEmpty()) return null
        ensureDir()
        val dir = "$baseDir/$name"
        mkdir(dir, 0x1FFu)
        return dir
    }

    /** 按绝对路径写入二进制；成功返回 true。 */
    fun writeBytes(path: String, bytes: ByteArray): Boolean {
        val file = fopen(path, "wb") ?: return false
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

    /** 按绝对路径读取二进制；读取失败返回 null。 */
    fun readBytes(path: String): ByteArray? {
        val file = fopen(path, "rb") ?: return null
        return try {
            var result = ByteArray(0)
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = buffer.usePinned { pinned ->
                    fread(pinned.addressOf(0), 1u, buffer.size.toULong(), file)
                }
                if (read == 0uL) break
                val n = read.toInt()
                val next = ByteArray(result.size + n)
                result.copyInto(next, 0, 0, result.size)
                buffer.copyInto(next, result.size, 0, n)
                result = next
            }
            result
        } finally {
            fclose(file)
        }
    }

    fun removeFile(path: String) {
        platform.posix.remove(path)
    }

    fun fileExists(path: String): Boolean = platform.posix.access(path, 0) == 0

    fun read(name: String): String? {
        if (baseDir.isEmpty()) return null
        val file = fopen("$baseDir/$name", "rb") ?: return null
        return try {
            val buffer = ByteArray(64 * 1024)
            val builder = StringBuilder()
            while (true) {
                val read = buffer.usePinned { pinned ->
                    fread(pinned.addressOf(0), 1u, buffer.size.toULong(), file)
                }
                if (read == 0uL) break
                val chunk = buffer.copyOf(read.toInt())
                builder.append(chunk.decodeToString())
            }
            builder.toString()
        } finally {
            fclose(file)
        }
    }

    fun write(name: String, text: String) {
        if (baseDir.isEmpty()) return
        ensureDir()
        val file = fopen("$baseDir/$name", "wb") ?: return
        try {
            val bytes = text.encodeToByteArray()
            var offset = 0
            while (offset < bytes.size) {
                val chunkStart = offset
                val written = bytes.usePinned { pinned ->
                    fwrite(pinned.addressOf(chunkStart), 1u, (bytes.size - chunkStart).toULong(), file)
                }
                if (written == 0uL) break
                offset += written.toInt()
            }
        } finally {
            fclose(file)
        }
    }
}

/** 记录文件编解码：行 = 记录，单元格 = 字段。 */
internal object Records {

    private const val FIELD = '\u001E'
    private const val ROW = '\u001D'

    fun encode(rows: List<List<String>>): String = rows.joinToString(ROW.toString()) { row ->
        row.joinToString(FIELD.toString()) { cell ->
            cell.replace(FIELD, ' ').replace(ROW, ' ')
        }
    }

    fun decode(text: String?): List<List<String>> {
        if (text.isNullOrBlank()) return emptyList()
        return text.split(ROW).filter { it.isNotEmpty() }.map { it.split(FIELD) }
    }
}

@OptIn(ExperimentalForeignApi::class)
fun configureOhosStorage(dir: String) {
    OhosStorage.configure(dir)
}

/** 供 C++ 包装层调用：ArkTS 侧把 `context.filesDir` 传进来。 */
@OptIn(ExperimentalForeignApi::class, kotlin.experimental.ExperimentalNativeApi::class)
@kotlin.native.CName("pwSetStorageDir")
fun pwSetStorageDir(dir: CPointer<ByteVar>?) {
    OhosStorage.configure(dir?.toKString() ?: "")
}

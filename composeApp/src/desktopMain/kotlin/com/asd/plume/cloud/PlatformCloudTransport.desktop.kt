package com.asd.plume.cloud

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * 桌面端（JVM）云同步传输：基于 [HttpURLConnection] 的最小 HTTP/1.1 客户端。
 *
 * - 连接超时 10s、读取超时 30s；
 * - 请求体按 UTF-8 写出，响应体优先从 inputStream 读取，状态码 >= 400 时从 errorStream 读取；
 * - 所有网络异常统一包装成 [CloudTransportException]，由 [CloudSyncService] 转成用户可见的错误。
 *
 * 整个阻塞调用放在 [Dispatchers.IO] 上执行，不阻塞调用方协程所在的（主）线程。
 */
fun createPlatformCloudTransport(): CloudTransport = DesktopHttpCloudTransport()

private class DesktopHttpCloudTransport : CloudTransport {
    override suspend fun send(request: CloudHttpRequest): CloudHttpResponse = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val url = URL(request.url)
            val opened = url.openConnection()
            if (opened !is HttpURLConnection) {
                throw CloudTransportException("不支持的地址: ${request.url}")
            }
            connection = opened
            connection.requestMethod = request.method
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.useCaches = false
            for ((name, value) in request.headers) {
                connection.setRequestProperty(name, value)
            }
            val body = request.body
            if (body != null) {
                connection.doOutput = true
                val bytes = body.encodeToByteArray()
                connection.outputStream.use { out ->
                    out.write(bytes)
                    out.flush()
                }
            }
            val status = connection.responseCode
            val stream = if (status >= 400) connection.errorStream else connection.inputStream
            val responseBody = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            val headers = mutableMapOf<String, String>()
            connection.headerFields.forEach { (name, values) ->
                if (name != null && values != null) {
                    headers[name] = values.joinToString(", ")
                }
            }
            CloudHttpResponse(status = status, body = responseBody, headers = headers)
        } catch (e: CloudTransportException) {
            throw e
        } catch (e: IOException) {
            throw CloudTransportException(e.message ?: "网络错误", e)
        } catch (e: SecurityException) {
            throw CloudTransportException(e.message ?: "网络访问被拒绝", e)
        } finally {
            connection?.disconnect()
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 30_000
    }
}

/**
 * 桌面端持久化：把云同步状态（会话 + cursor + dirty 键）写进 `<dataDir>/cloud-sync.json`。
 *
 * 写入先落到同目录临时文件，再做原子 move（不支持 ATOMIC_MOVE 的文件系统退回 REPLACE_EXISTING），
 * 避免写到一半崩溃留下半截 JSON。读取失败（文件不存在 / 不可读）返回 null，由服务当作无状态处理。
 */
class FileCloudStateStore(private val file: File) : CloudStateStore {

    override fun read(): String? = try {
        if (file.isFile) file.readText(Charsets.UTF_8) else null
    } catch (_: Exception) {
        null
    }

    override fun write(value: String) {
        try {
            file.parentFile?.mkdirs()
            val temp = File(file.parentFile, file.name + ".tmp")
            temp.writeText(value, Charsets.UTF_8)
            try {
                Files.move(
                    temp.toPath(),
                    file.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: Exception) {
                Files.move(
                    temp.toPath(),
                    file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
        } catch (_: Exception) {
            // 状态落盘失败不阻断同步：内存里的会话/游标仍可用，下次成功时再写。
        }
    }

    override fun clear() {
        try {
            if (file.exists()) file.delete()
        } catch (_: Exception) {
            // 忽略删除失败
        }
    }
}

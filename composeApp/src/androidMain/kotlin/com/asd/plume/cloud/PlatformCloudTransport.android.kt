package com.asd.plume.cloud

import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Android 端云同步传输：与桌面端同样的 [HttpURLConnection] 实现（独立复制一份，
 * 不依赖桌面 source set 的代码）。阻塞调用放在 [Dispatchers.IO]。
 */
fun createPlatformCloudTransport(): CloudTransport = AndroidHttpCloudTransport()

private class AndroidHttpCloudTransport : CloudTransport {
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
 * Android 端持久化：SharedPreferences 文件由入口指定（"plume_cloud"），键固定为 "state"。
 */
class SharedPreferencesCloudStateStore(
    private val prefs: SharedPreferences
) : CloudStateStore {

    override fun read(): String? = try {
        prefs.getString(KEY, null)
    } catch (_: Exception) {
        null
    }

    override fun write(value: String) {
        prefs.edit().putString(KEY, value).apply()
    }

    override fun clear() {
        prefs.edit().remove(KEY).apply()
    }

    private companion object {
        const val KEY = "state"
    }
}

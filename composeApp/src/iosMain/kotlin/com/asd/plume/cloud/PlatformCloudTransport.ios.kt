@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.asd.plume.cloud

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSData
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSURL
import platform.Foundation.NSURLSession
import platform.Foundation.NSUserDefaults
import platform.posix.memcpy
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * iOS 端云同步传输：NSURLSession + NSMutableURLRequest。
 *
 * 协程层面用 [suspendCancellableCoroutine] 挂起，回调里恢复；取消时同时取消 NSURLSessionDataTask。
 * 网络/URL 错误统一转成 [CloudTransportException]，由 CloudSyncService 决定是展示还是转成 SignedOut。
 * 非 HTTP 响应（status == 0）保留原始响应体，由上层按服务器错误处理。
 */
fun createPlatformCloudTransport(): CloudTransport = IosUrlSessionCloudTransport()

private class IosUrlSessionCloudTransport : CloudTransport {
    override suspend fun send(request: CloudHttpRequest): CloudHttpResponse =
        suspendCancellableCoroutine { continuation ->
            val nsUrl = NSURL(string = request.url)
            if (nsUrl == null) {
                continuation.resumeWithException(CloudTransportException("无效的服务器地址: ${request.url}"))
                return@suspendCancellableCoroutine
            }
            val nsRequest = NSMutableURLRequest(uRL = nsUrl)
            nsRequest.HTTPMethod = request.method
            for ((name, value) in request.headers) {
                nsRequest.setValue(value, forHTTPHeaderField = name)
            }
            val body = request.body
            if (body != null) {
                val bytes = body.encodeToByteArray()
                nsRequest.HTTPBody = if (bytes.isEmpty()) null else bytes.toNSData()
            }
            val task = NSURLSession.sharedSession.dataTaskWithRequest(nsRequest) { data, response, error ->
                if (error != null) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(
                            CloudTransportException(error.localizedDescription.ifBlank { "网络错误" })
                        )
                    }
                    return@dataTaskWithRequest
                }
                val http = response as? NSHTTPURLResponse
                val status = http?.statusCode?.toInt() ?: 0
                val headers = mutableMapOf<String, String>()
                http?.allHeaderFields?.forEach { entry ->
                    val key = entry.key
                    val value = entry.value
                    if (key != null && value != null) {
                        headers[key.toString()] = value.toString()
                    }
                }
                val text = data?.toByteArray()?.decodeToString() ?: ""
                if (continuation.isActive) {
                    continuation.resume(
                        CloudHttpResponse(status = status, body = text, headers = headers)
                    )
                }
            }
            continuation.invokeOnCancellation { task.cancel() }
            task.resume()
        }
}

private fun ByteArray.toNSData(): NSData = usePinned { pinned ->
    NSData.dataWithBytes(pinned.addressOf(0), size.toULong())
}

private fun NSData.toByteArray(): ByteArray {
    val len = length.toInt()
    if (len <= 0) return ByteArray(0)
    val out = ByteArray(len)
    out.usePinned { pinned ->
        memcpy(pinned.addressOf(0), bytes, length)
    }
    return out
}

/**
 * iOS 端持久化：NSUserDefaults 的 "plume.cloud.state" 键保存不透明的同步状态 JSON 字符串。
 */
class UserDefaultsCloudStateStore : CloudStateStore {
    private val defaults = NSUserDefaults.standardUserDefaults

    override fun read(): String? = defaults.stringForKey(KEY)

    override fun write(value: String) {
        defaults.setObject(value, forKey = KEY)
    }

    override fun clear() {
        defaults.removeObjectForKey(KEY)
    }

    private companion object {
        const val KEY = "plume.cloud.state"
    }
}

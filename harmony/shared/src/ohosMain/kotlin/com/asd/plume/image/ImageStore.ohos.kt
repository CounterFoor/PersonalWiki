@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.asd.plume.image

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.asd.plume.data.OhosStorage
import com.asd.plume.platform.invokeImagePickSink
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.toKString
import kotlin.experimental.ExperimentalNativeApi
import platform.posix.time

/**
 * 鸿蒙端图片仓库：把系统选择器选中的图片复制进应用沙箱 `filesDir/images/`。
 *
 * 为什么走沙箱文件而不是相册 uri：正文里只保存 `image://<id>`，
 * 下次打开要能读回字节重新解码；相册 uri 受授权与生命周期影响，不适合当长期引用。
 */
class OhosImageStore : ImageStore {

    override val isSupported: Boolean get() = OhosStorage.isReady

    override suspend fun save(fileName: String, bytes: ByteArray): String? {
        val dir = OhosStorage.ensureSubDir(DIR) ?: return null
        val id = newId(fileName)
        return if (OhosStorage.writeBytes("$dir/$id", bytes)) id else null
    }

    override suspend fun load(id: String): ByteArray? {
        val dir = OhosStorage.ensureSubDir(DIR) ?: return null
        return OhosStorage.readBytes("$dir/$id")
    }

    override suspend fun delete(id: String) {
        val dir = OhosStorage.ensureSubDir(DIR) ?: return
        OhosStorage.removeFile("$dir/$id")
    }

    override suspend fun exists(id: String): Boolean {
        val dir = OhosStorage.ensureSubDir(DIR) ?: return false
        return OhosStorage.fileExists("$dir/$id")
    }

    private fun newId(fileName: String): String {
        val stamp = time(null)
        val safe = fileName.filter { it.isLetterOrDigit() || it == '.' || it == '-' }
            .ifBlank { "image.bin" }
        return "img-$stamp-$safe"
    }

    private companion object {
        const val DIR = "images"
    }
}

@Composable
actual fun rememberImageStore(): ImageStore = remember { OhosImageStore() }

/** 等待系统选择结果的一次性回调（同一时刻只有一个选择器）。 */
private var pendingPick: ((ImagePickResult) -> Unit)? = null

@Composable
actual fun rememberImagePicker(onResult: (ImagePickResult) -> Unit): ImagePickerLauncher {
    val latest = rememberUpdatedState(onResult)
    return remember {
        ImagePickerLauncher(isSupported = true) {
            pendingPick = { result -> latest.value(result) }
            if (!invokeImagePickSink()) {
                pendingPick = null
                latest.value(ImagePickResult.Unsupported("当前设备暂不支持从相册选图"))
            }
        }
    }
}

/**
 * ArkTS 侧选完图后回调进来。code：1 成功（path 为沙箱内绝对路径）、0 取消、2 失败（path 为错误信息）。
 */
@OptIn(ExperimentalNativeApi::class)
@CName("pwOnImagePicked")
fun pwOnImagePicked(code: Int, name: CPointer<ByteVar>?, pathOrMessage: CPointer<ByteVar>?) {
    val callback = pendingPick ?: return
    pendingPick = null
    val fileName = name?.toKString().orEmpty().ifBlank { "image.bin" }
    val detail = pathOrMessage?.toKString().orEmpty()
    when (code) {
        1 -> {
            val bytes = if (detail.isEmpty()) null else OhosStorage.readBytes(detail)
            callback(
                if (bytes == null || bytes.isEmpty()) {
                    ImagePickResult.Failed("读取图片失败：$detail")
                } else {
                    ImagePickResult.Picked(fileName = fileName, bytes = bytes)
                }
            )
        }
        0 -> callback(ImagePickResult.Cancelled)
        else -> callback(ImagePickResult.Failed(detail.ifEmpty { "选择图片失败" }))
    }
}

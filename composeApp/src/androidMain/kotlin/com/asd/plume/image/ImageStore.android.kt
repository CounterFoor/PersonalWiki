package com.asd.plume.image

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Android 图片仓库：图片复制到 `filesDir/images/`（应用私有目录，卸载即清）。
 * 正文里只存 id，重启/换进程后仍按 id 读回。
 */
class AndroidImageStore(private val baseDir: File) : ImageStore {

    override val isSupported: Boolean = true

    override suspend fun save(fileName: String, bytes: ByteArray): String? = withContext(Dispatchers.IO) {
        runCatching {
            if (bytes.isEmpty()) return@runCatching null
            if (!baseDir.isDirectory && !baseDir.mkdirs()) return@runCatching null
            val candidate = MarkdownImages.newId(System.currentTimeMillis(), fileName)
            val id = MarkdownImages.nextAvailableId(candidate) { File(baseDir, it).exists() }
            File(baseDir, id).writeBytes(bytes)
            id
        }.getOrNull()
    }

    override suspend fun load(id: String): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            val file = resolve(id) ?: return@runCatching null
            if (file.isFile) file.readBytes() else null
        }.getOrNull()
    }

    override suspend fun delete(id: String) {
        withContext(Dispatchers.IO) {
            resolve(id)?.delete()
        }
    }

    override suspend fun exists(id: String): Boolean = withContext(Dispatchers.IO) {
        resolve(id)?.isFile == true
    }

    private fun resolve(id: String): File? {
        if (!MarkdownImages.isValidId(id)) return null
        return File(MarkdownImages.resolvePath(baseDir.path, id))
    }
}

@Composable
actual fun rememberImageStore(): ImageStore {
    val context = LocalContext.current.applicationContext
    return remember(context) { AndroidImageStore(File(context.filesDir, "images")) }
}

@Composable
actual fun rememberImagePicker(onResult: (ImagePickResult) -> Unit): ImagePickerLauncher {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latest = rememberUpdatedState(onResult)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            latest.value(ImagePickResult.Cancelled)
        } else {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching { readPickedImage(context, uri) }
                        .getOrElse { ImagePickResult.Failed(it.message ?: "读取图片失败") }
                }
                latest.value(result)
            }
        }
    }
    return remember(picker) {
        ImagePickerLauncher(isSupported = true) {
            // 系统文档选择器（SAF），不需要存储权限
            picker.launch(arrayOf("image/*"))
        }
    }
}

private fun readPickedImage(context: Context, uri: Uri): ImagePickResult {
    val name = queryDisplayName(context, uri) ?: uri.lastPathSegment ?: "image.png"
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: return ImagePickResult.Failed("无法打开所选图片")
    if (bytes.isEmpty()) return ImagePickResult.Failed("图片文件为空")
    return ImagePickResult.Picked(name, bytes)
}

private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver
        .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
}.getOrNull()

package com.asd.plume.image

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.io.FilenameFilter
import com.asd.plume.platform.DesktopPaths

/**
 * 桌面端图片仓库：图片复制到应用数据目录下的 `images/`，与数据库同级
 * （Windows 为 `%APPDATA%\ASD\Plume\images`，见 [com.asd.plume.platform.DesktopPaths]）。
 * 文件名就是 markdown 里的 id，重启后仍按 id 读回。
 */
class DesktopImageStore(
    private val baseDir: File = defaultImagesDir()
) : ImageStore {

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

    companion object {
        /** 与桌面端数据库同一个应用目录。 */
        fun defaultImagesDir(): File = DesktopPaths.imagesDir()
    }
}

@Composable
actual fun rememberImageStore(): ImageStore = remember { DesktopImageStore() }

@Composable
actual fun rememberImagePicker(onResult: (ImagePickResult) -> Unit): ImagePickerLauncher {
    val latest = rememberUpdatedState(onResult)
    return remember {
        ImagePickerLauncher(isSupported = true) {
            val result = runCatching { DesktopImagePicker.pick() }
                .getOrElse { ImagePickResult.Failed(it.message ?: "无法读取所选图片") }
            latest.value(result)
        }
    }
}

/** 桌面端用 AWT 原生文件对话框；只在桌面主线程（Compose UI 线程）调用。 */
private object DesktopImagePicker {
    fun pick(): ImagePickResult {
        val dialog = FileDialog(null as Frame?, "插入图片", FileDialog.LOAD)
        dialog.filenameFilter = FilenameFilter { _, name -> MarkdownImages.isSupportedImage(name) }
        dialog.isVisible = true
        val directory = dialog.directory ?: return ImagePickResult.Cancelled
        val fileName = dialog.file ?: return ImagePickResult.Cancelled
        val file = File(directory, fileName)
        if (!file.isFile) return ImagePickResult.Cancelled
        val bytes = file.readBytes()
        if (bytes.isEmpty()) return ImagePickResult.Failed("图片文件为空")
        return ImagePickResult.Picked(file.name, bytes)
    }
}

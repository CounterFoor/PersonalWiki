package com.asd.plume.image

import androidx.compose.runtime.Composable

/**
 * 端侧图片仓库：把用户选中的图片复制进应用数据目录，并按 id 读回。
 *
 * 接口刻意只用「字节」描述，不暴露平台文件类型，这样 commonMain 的编辑器、
 * 渲染器与测试都用同一套契约；各平台只负责真实的落盘位置：
 * - Desktop：`~/.plume/images/`
 * - Android：`filesDir/images/`
 * - iOS / 鸿蒙：暂不实现，[isSupported] 为 false，UI 给诚实提示
 */
interface ImageStore {
    /** 当前平台是否实现了图片导入与读回。 */
    val isSupported: Boolean

    /** 保存一份图片字节，返回可写进正文的图片 id；失败返回 null。 */
    suspend fun save(fileName: String, bytes: ByteArray): String?

    /** 按 id 读回图片字节；不存在或读取失败返回 null。 */
    suspend fun load(id: String): ByteArray?

    suspend fun delete(id: String)

    suspend fun exists(id: String): Boolean
}

/** 未实现图片能力的平台用这个空实现，避免到处判空。 */
object UnsupportedImageStore : ImageStore {
    override val isSupported: Boolean = false
    override suspend fun save(fileName: String, bytes: ByteArray): String? = null
    override suspend fun load(id: String): ByteArray? = null
    override suspend fun delete(id: String) = Unit
    override suspend fun exists(id: String): Boolean = false
}

/** 系统文件/文档选择器的结果。 */
sealed interface ImagePickResult {
    data class Picked(val fileName: String, val bytes: ByteArray) : ImagePickResult
    data object Cancelled : ImagePickResult
    data class Unsupported(val message: String) : ImagePickResult
    data class Failed(val message: String) : ImagePickResult
}

/**
 * 图片选择器句柄。平台实现负责弹系统选择器；
 * [launch] 在不受支持的平台上直接回调 `ImagePickResult.Unsupported`。
 */
class ImagePickerLauncher(
    val isSupported: Boolean,
    private val launchImpl: () -> Unit
) {
    fun launch() = launchImpl()
}

/** 当前平台的图片仓库；同一组合内复用同一实例。 */
@Composable
expect fun rememberImageStore(): ImageStore

/** 当前平台的图片选择器；用户选完/取消后回调 [onResult]。 */
@Composable
expect fun rememberImagePicker(onResult: (ImagePickResult) -> Unit): ImagePickerLauncher

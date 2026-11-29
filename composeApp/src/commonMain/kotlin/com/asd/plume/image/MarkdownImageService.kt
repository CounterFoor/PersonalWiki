package com.asd.plume.image

/** 导入一张图片的结果：成功时同时给出 id 与可直接插入正文的 markdown 片段。 */
sealed interface ImageImportResult {
    data class Imported(val id: String, val markdown: String) : ImageImportResult
    data object Unsupported : ImageImportResult
    data class Failed(val message: String) : ImageImportResult
}

/**
 * 「选择图片 → 落盘 → 生成正文片段」的共用逻辑。
 *
 * UI 只拿到 [ImagePickResult]，之后的校验、命名、写盘与 markdown 生成都在这里，
 * 这样平台层不需要各自拼字符串，测试也能用假的 [ImageStore] 覆盖全部分支。
 */
class MarkdownImageService(private val store: ImageStore) {

    suspend fun import(fileName: String, bytes: ByteArray, alt: String? = null): ImageImportResult {
        if (!store.isSupported) return ImageImportResult.Unsupported
        if (bytes.isEmpty()) return ImageImportResult.Failed("图片内容为空")
        val id = store.save(fileName, bytes) ?: return ImageImportResult.Failed("图片写入失败")
        val fallbackAlt = fileName.substringBeforeLast('.').ifBlank { "图片" }
        val markdown = MarkdownImages.format(id = id, alt = alt?.ifBlank { fallbackAlt } ?: fallbackAlt)
        return ImageImportResult.Imported(id = id, markdown = markdown)
    }

    suspend fun load(id: String): ByteArray? = store.load(id)
}

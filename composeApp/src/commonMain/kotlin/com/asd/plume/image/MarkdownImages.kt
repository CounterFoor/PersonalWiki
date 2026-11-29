package com.asd.plume.image

/** 解析出来的一条本地图片引用。 */
data class MarkdownImageRef(val id: String, val alt: String)

/**
 * `![alt](image://<id>)` 这层约定的全部纯逻辑：解析、生成、id 校验与落盘路径。
 *
 * 图片本体不写进 markdown / 数据库，只写一个应用数据目录内的 id；
 * 这样笔记正文保持轻量，跨设备同步时也不会把二进制塞进文本里。
 */
object MarkdownImages {
    /** 本地图片引用的协议前缀。 */
    const val SCHEME = "image://"

    /** 允许导入的图片扩展名（大小写不敏感）。 */
    val supportedExtensions = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")

    private val REFERENCE = Regex("""!\[([^\]]*)]\(\s*image://([^)\s]+)\s*\)""")
    private val STRICT_LINE = Regex("""^!\[([^\]]*)]\(\s*image://([^)\s]+)\s*\)$""")
    private val ID_PATTERN = Regex("""^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$""")

    /** 整行就是一个图片引用时返回它；正文中的行内引用不在此列。 */
    fun parseReference(line: String): MarkdownImageRef? {
        val match = STRICT_LINE.matchEntire(line.trim()) ?: return null
        val id = match.groupValues[2]
        if (!isValidId(id)) return null
        return MarkdownImageRef(id = id, alt = match.groupValues[1])
    }

    /** 正文里出现的全部本地图片引用（用于统计、孤儿图片清理等）。 */
    fun referencesIn(text: String): List<MarkdownImageRef> =
        REFERENCE.findAll(text)
            .mapNotNull { match ->
                val id = match.groupValues[2]
                if (isValidId(id)) MarkdownImageRef(id, match.groupValues[1]) else null
            }
            .toList()

    fun idsIn(text: String): List<String> = referencesIn(text).map { it.id }.distinct()

    /** 生成写进正文的引用；id 必须是合法 id，alt 里的 `]` 会被去掉。 */
    fun format(id: String, alt: String): String {
        require(isValidId(id)) { "非法图片 id: $id" }
        val safeAlt = alt.replace("[", "").replace("]", "").trim()
        return "![$safeAlt]($SCHEME$id)"
    }

    /**
     * id 会直接拼进文件路径，所以必须是「不含分隔符与 `..` 的简单文件名」，
     * 这样才能挡住 `image://../../secret` 这类路径穿越。
     */
    fun isValidId(id: String): Boolean =
        id.length in 1..128 && ID_PATTERN.matches(id) && !id.contains("..")

    fun isSupportedImage(fileName: String): Boolean =
        fileName.substringAfterLast('.', "").lowercase() in supportedExtensions

    /**
     * 把用户选中的文件名压成安全的落盘名：去掉目录部分与路径分隔符，
     * 非 ASCII / 特殊字符统一换成 `-`，扩展名不在白名单时退回 png。
     */
    fun sanitizeFileName(rawName: String): String {
        val base = rawName.substringAfterLast('/').substringAfterLast('\\').trim()
        val dot = base.lastIndexOf('.')
        val rawExt = if (dot > 0) base.substring(dot + 1).lowercase() else ""
        val ext = if (rawExt in supportedExtensions) rawExt else "png"
        val stem = (if (dot > 0) base.substring(0, dot) else base)
            .map { ch -> if (ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '-' || ch == '_') ch else '-' }
            .joinToString("")
            .trim('-', '_')
            .ifBlank { "image" }
            .take(48)
        return "$stem.$ext"
    }

    /** 生成候选 id：时间戳前缀保证大致有序，便于排查与后续清理。 */
    fun newId(timestampMillis: Long, fileName: String): String =
        "$timestampMillis-${sanitizeFileName(fileName)}"

    /** 同名同毫秒时追加 `-2`、`-3`…，保证 id 唯一。 */
    fun nextAvailableId(baseId: String, taken: (String) -> Boolean): String {
        if (!taken(baseId)) return baseId
        val dot = baseId.lastIndexOf('.')
        val stem = if (dot > 0) baseId.substring(0, dot) else baseId
        val ext = if (dot > 0) baseId.substring(dot) else ""
        var counter = 2
        while (true) {
            val candidate = "$stem-$counter$ext"
            if (!taken(candidate)) return candidate
            counter++
        }
    }

    /** 应用数据目录 + id → 平台文件路径（统一用 `/` 拼接，Windows 也能识别）。 */
    fun resolvePath(baseDir: String, id: String): String {
        require(isValidId(id)) { "非法图片 id: $id" }
        val dir = baseDir.replace('\\', '/').trimEnd('/')
        return "$dir/$id"
    }
}

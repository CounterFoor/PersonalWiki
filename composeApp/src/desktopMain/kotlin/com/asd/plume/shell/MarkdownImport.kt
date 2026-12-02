package com.asd.plume.shell

import com.asd.plume.navigation.NoteDraft
import com.asd.plume.navigation.Notices
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * `.md` → 未保存草稿（设计 D19 / D20）。
 *
 * 三条规则：
 * 1. **只读**：原文件永远不改写，用户保存的是 SQLite 里的新笔记；
 * 2. **编码两级回退**：UTF-8（去 BOM）严格解码 → 失败回退系统默认字符集 → 再失败给明确提示；
 * 3. **8 MB 上限**：避免把巨型日志塞进库（D20）。
 *
 * 这一层刻意不碰 UI、不碰注册表，纯函数式，方便单元测试。
 */
object MarkdownImport {

    /** 单文件上限（D20）：8 MB。 */
    const val MAX_BYTES: Long = 8L * 1024 * 1024

    /** 一次最多打开 8 个路径（D18 的协议上限，与 `DesktopArgs.MAX_OPEN_PATHS` 一致）。 */
    const val MAX_FILES: Int = 8

    const val EXTENSION: String = "md"

    sealed interface Result {
        data class Loaded(val draft: NoteDraft) : Result
        data class Rejected(val reason: String) : Result
    }

    /** 解码结果：失败时必须带上能给人看的原因（D20 / t8）。 */
    sealed interface Decoded {
        data class Text(val value: String) : Decoded
        data class Failed(val reason: String) : Decoded
    }

    /** 一批路径的导入结果。 */
    data class Batch(
        /** 本次新导入的草稿。 */
        val drafts: List<NoteDraft> = emptyList(),
        /** 无法导入的文件与原因（每条都已是可展示的中文）。 */
        val problems: List<String> = emptyList(),
        /** 本进程里已经导入过、这次只做聚焦的路径。 */
        val duplicates: List<String> = emptyList(),
        /** 超过 [MAX_FILES] 被忽略的数量。 */
        val ignored: Int = 0,
    ) {
        val isEmpty: Boolean get() = drafts.isEmpty() && problems.isEmpty() && duplicates.isEmpty() && ignored == 0
    }

    fun isMarkdown(path: String): Boolean =
        path.substringAfterLast('.', "").equals(EXTENSION, ignoreCase = true)

    /** 标题 = 文件名去扩展名；`a.b.md` → `a.b`，名称为空时退回文件名。 */
    fun titleFor(file: File): String =
        file.name.substringBeforeLast('.').trim().ifBlank { file.name }

    fun load(path: String): Result = load(File(path))

    fun load(file: File): Result {
        if (!isMarkdown(file.name)) {
            return Result.Rejected("只支持 Markdown 文件（.md）：${file.name}")
        }
        if (!file.exists()) {
            return Result.Rejected("找不到文件：${file.path}")
        }
        if (!file.isFile) {
            return Result.Rejected("这不是一个文件：${file.path}")
        }
        if (file.length() > MAX_BYTES) {
            return Result.Rejected("文件过大（${formatSize(file.length())}），羽记最多导入 8 MB：${file.name}")
        }
        val bytes = try {
            file.readBytes()
        } catch (error: IOException) {
            return Result.Rejected("读取失败：${file.name}（${error.message ?: error.javaClass.simpleName}）")
        }
        // 读的瞬间文件可能被别的程序写大，再核一次。
        if (bytes.size.toLong() > MAX_BYTES) {
            return Result.Rejected("文件过大（${formatSize(bytes.size.toLong())}），羽记最多导入 8 MB：${file.name}")
        }
        val text = when (val decoded = decodeDetailed(bytes)) {
            is Decoded.Text -> decoded.value
            is Decoded.Failed -> return Result.Rejected("无法解码文本：${file.name}——${decoded.reason}")
        }
        return Result.Loaded(
            NoteDraft(
                title = titleFor(file),
                body = text,
                sourcePath = file.absolutePath,
            )
        )
    }

    /** 批量导入，不理会去重（去重见 [DraftImporter]）。 */
    fun loadAll(paths: List<String>): Batch {
        val drafts = mutableListOf<NoteDraft>()
        val problems = mutableListOf<String>()
        paths.take(MAX_FILES).forEach { path ->
            when (val result = load(path)) {
                is Result.Loaded -> drafts += result.draft
                is Result.Rejected -> problems += result.reason
            }
        }
        return Batch(
            drafts = drafts,
            problems = problems,
            ignored = (paths.size - MAX_FILES).coerceAtLeast(0),
        )
    }

    /**
     * 解码：UTF-8（去 BOM）严格 → 系统默认字符集严格；都失败返回 null。
     *
     * 严格解码是刻意的：GBK 文本能被宽松 UTF-8 解出一堆替换符，比「打不开」更糟（D20）。
     */
    fun decode(bytes: ByteArray): String? =
        (decodeDetailed(bytes) as? Decoded.Text)?.value

    /**
     * 带失败原因的解码（t8）。
     *
     * 顺序不变：UTF-16 BOM → 去 UTF-8 BOM → 严格 UTF-8 → 回退字符集（默认系统字符集）。
     * 任何一步失败都返回带原因（编码名、缺模块、坏字节）的 [Decoded.Failed]，
     * 由调用方拼上文件名后展示——不允许再出现「双击没反应」。
     *
     * @param fallbackCharsetName 仅供测试注入回退字符集；生产路径为 null（= 系统默认字符集）。
     */
    fun decodeDetailed(bytes: ByteArray, fallbackCharsetName: String? = null): Decoded {
        // 带 BOM 的 UTF-16 若按 UTF-8 读会整篇失败，而回退 GBK 只会得到乱码，先认 BOM。
        if (bytes.size >= 2) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            val utf16 = when {
                b0 == 0xFF && b1 == 0xFE -> Charsets.UTF_16LE
                b0 == 0xFE && b1 == 0xFF -> Charsets.UTF_16BE
                else -> null
            }
            if (utf16 != null) {
                val body = bytes.copyOfRange(2, bytes.size)
                val text = decodeStrict(body, utf16)
                return if (text != null) {
                    Decoded.Text(text)
                } else {
                    Decoded.Failed("文件带 ${utf16.name()} BOM，但内容不是合法的 ${utf16.name()} 文本（可能被截断或编码标错了）。")
                }
            }
        }
        val withoutBom = if (hasUtf8Bom(bytes)) bytes.copyOfRange(3, bytes.size) else bytes
        decodeStrict(withoutBom, Charsets.UTF_8)?.let { return Decoded.Text(it) }

        val fallback = resolveFallbackCharset(fallbackCharsetName)
            ?: return Decoded.Failed(
                fallbackCharsetName?.let { name ->
                    "不是合法的 UTF-8，而当前运行时缺少字符集 $name 的实现" +
                        "（jpackage/jlink 裁剪掉了 jdk.charsets 模块）。请用包含 jdk.charsets 的构建打开，或先把文件转成 UTF-8。"
                } ?: (
                    "不是合法的 UTF-8，且当前运行时没有可用的系统默认字符集" +
                        "（jlink 裁剪掉了 jdk.charsets 模块）。请先把文件转成 UTF-8 再打开。"
                    )
            )
        if (fallback == Charsets.UTF_8) {
            return Decoded.Failed(
                "既不是合法的 UTF-8（已按严格模式尝试），系统默认字符集也是 UTF-8，没有其它可回退的编码。" +
                    "可能是 GB18030 / Big5 等编码，请先转成 UTF-8 再打开。"
            )
        }
        val text = decodeStrict(withoutBom, fallback)
        return if (text != null) {
            Decoded.Text(text)
        } else {
            Decoded.Failed(
                "既不是合法的 UTF-8，也不是系统默认字符集 ${fallback.name()}。" +
                    "可能是 GB18030 / Big5 等其它编码，请先转成 UTF-8 再打开。"
            )
        }
    }

    /** 回退字符集；不可用（缺 jdk.charsets 或名字非法）时返回 null，由调用方给原因。 */
    private fun resolveFallbackCharset(name: String?): Charset? {
        if (name != null) {
            return try {
                Charset.forName(name)
            } catch (error: RuntimeException) {
                null // IllegalCharsetNameException / UnsupportedCharsetException
            }
        }
        // JDK 18+ 的 Charset.defaultCharset() 恒为 UTF-8（JEP 400），拿不到系统 ANSI 代码页；
        // 真正代表「中文 Windows 的本地编码」的是 native.encoding（GBK），所以先问它。
        val native = System.getProperty("native.encoding")
        if (!native.isNullOrBlank() && !native.equals("UTF-8", ignoreCase = true)) {
            charsetOrNull(native)?.let { return it }
        }
        charsetOrNull(Charset.defaultCharset().name())?.let { if (it != Charsets.UTF_8) return it }
        // 兜底：native.encoding 缺失时，中文环境几乎总是 GB18030（GBK 的超集）。
        return charsetOrNull("GB18030")?.takeIf { it != Charsets.UTF_8 }
    }

    private fun charsetOrNull(name: String): Charset? = try {
        Charset.forName(name)
    } catch (error: RuntimeException) {
        null // 名字非法或运行时没打包该字符集（jdk.charsets 缺失）
    }

    private fun decodeStrict(bytes: ByteArray, charset: Charset): String? = try {
        charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    } catch (error: CharacterCodingException) {
        null
    }

    private fun hasUtf8Bom(bytes: ByteArray): Boolean =
        bytes.size >= 3 &&
            (bytes[0].toInt() and 0xFF) == 0xEF &&
            (bytes[1].toInt() and 0xFF) == 0xBB &&
            (bytes[2].toInt() and 0xFF) == 0xBF

    private fun formatSize(bytes: Long): String = when {
        bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / 1024.0 / 1024.0)
        bytes >= 1024L -> String.format("%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}

/**
 * 进程内的「规范化路径 → 已导入草稿」会话映射（设计 D19）。
 *
 * 同一个文件重复双击不应该开出第二份草稿：第二次只回报 [MarkdownImport.Batch.duplicates]，
 * 由外壳聚焦窗口即可。进程重启后映射消失——那时用户要么已经保存成笔记，要么想重新读一遍原文件。
 */
class DraftImporter(private val maxFiles: Int = MarkdownImport.MAX_FILES) {

    private val imported = LinkedHashMap<String, NoteDraft>()

    fun import(paths: List<String>): MarkdownImport.Batch {
        val drafts = mutableListOf<NoteDraft>()
        val problems = mutableListOf<String>()
        val duplicates = mutableListOf<String>()
        paths.take(maxFiles).forEach { path ->
            val key = canonicalKey(File(path))
            val seen = imported[key]
            if (seen != null) {
                duplicates += seen.sourcePath ?: path
                return@forEach
            }
            when (val result = MarkdownImport.load(path)) {
                is MarkdownImport.Result.Loaded -> {
                    imported[key] = result.draft
                    drafts += result.draft
                }

                is MarkdownImport.Result.Rejected -> problems += result.reason
            }
        }
        return MarkdownImport.Batch(
            drafts = drafts,
            problems = problems,
            duplicates = duplicates,
            ignored = (paths.size - maxFiles).coerceAtLeast(0),
        ).also { batch ->
            // t8：失败不能静默。第二实例只能把原因塞进协议响应，双击启动时没人看得见 stdout，
            // 所以由导入器自己把原因送到 App 的提示横幅（Notices 带 replay，窗口还没组好也不会丢）。
            if (batch.problems.isNotEmpty()) {
                Notices.show(batch.problems.joinToString("\n"))
            }
        }
    }

    fun reset() = imported.clear()

    private fun canonicalKey(file: File): String = try {
        file.canonicalPath
    } catch (error: IOException) {
        file.absolutePath
    }
}

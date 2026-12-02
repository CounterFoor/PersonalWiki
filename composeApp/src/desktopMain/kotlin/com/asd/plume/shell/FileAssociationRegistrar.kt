package com.asd.plume.shell

import com.asd.plume.platform.DesktopPaths
import java.io.File
import java.nio.charset.Charset
import java.text.SimpleDateFormat
import java.util.Date
import java.util.concurrent.TimeUnit
import java.util.prefs.Preferences

/**
 * `HKCU\Software\Classes` 下的键名（设计 D16 键表，逐条对应）。
 *
 * **只写 HKCU、只写这几个键**：`FileExts\.md\UserChoice` 从 Windows 8 起带用户 SID 参与
 * 的哈希保护，任何程序都写不进去，硬写会让资源管理器行为异常，这里连读都只读来展示。
 */
object AssocKeys {
    const val CLASSES = "HKCU\\Software\\Classes"
    const val PROG_ID = "Plume.md"
    const val PROG_DESCRIPTION = "Markdown 文档"

    const val PROG_ID_KEY = "$CLASSES\\$PROG_ID"
    const val PROG_ID_ICON_KEY = "$PROG_ID_KEY\\DefaultIcon"
    const val PROG_ID_COMMAND_KEY = "$PROG_ID_KEY\\shell\\open\\command"

    const val EXTENSION_KEY = "$CLASSES\\.md"
    const val OPEN_WITH_PROGIDS_KEY = "$EXTENSION_KEY\\OpenWithProgids"

    const val APPLICATIONS_KEY = "$CLASSES\\Applications\\Plume.exe"
    const val APPLICATIONS_COMMAND_KEY = "$APPLICATIONS_KEY\\shell\\open\\command"

    /** 只读：Windows 记住的用户选择。 */
    const val USER_CHOICE_KEY =
        "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\FileExts\\.md\\UserChoice"
}

/** 注册表值类型，只用到两种（键表里没有别的）。 */
enum class RegType(val arg: String) {
    SZ("REG_SZ"),
    NONE("REG_NONE"),
}

/** 一条注册表动作：既是可直接执行的 `reg.exe` 参数，也是给用户看的命令行。 */
sealed class RegStep {

    abstract val key: String

    abstract fun args(): List<String>

    abstract fun commandLine(): String

    data class AddValue(
        override val key: String,
        val name: String?,
        val type: RegType,
        val data: String,
    ) : RegStep() {
        override fun args(): List<String> = buildList {
            add("add")
            add(key)
            if (name == null) add("/ve") else { add("/v"); add(name) }
            add("/t")
            add(type.arg)
            add("/d")
            // reg.exe 的命令行解析器只认 `\"` 这种转义：给 /d 传 `"C:\x\Plume.exe" "%1"`
            // 时，JVM 会把它再包一层引号而 reg.exe 会把整体当成无效语法。实测（Java 21）
            // 传 `\"C:\x\Plume.exe\" \"%1\"` 才能写出带引号的 command 值。
            add(escapeForRegData(data))
            add("/f")
        }

        override fun commandLine(): String = render("reg", args())
    }

    data class DeleteValue(override val key: String, val name: String?) : RegStep() {
        override fun args(): List<String> = buildList {
            add("delete")
            add(key)
            if (name == null) add("/ve") else { add("/v"); add(name) }
            add("/f")
        }

        override fun commandLine(): String = render("reg", args())
    }

    data class DeleteKey(override val key: String) : RegStep() {
        override fun args(): List<String> = listOf("delete", key, "/f")

        override fun commandLine(): String = render("reg", args())
    }
}

/** 把一条 `reg.exe` 调用渲染成可以直接粘进 cmd 的一行命令（dry-run 与失败提示都用它）。 */
private fun render(executable: String, args: List<String>): String = buildString {
    append(executable)
    args.forEach { arg ->
        append(' ')
        append(quoteArg(arg))
    }
}

private fun quoteArg(arg: String): String =
    if (arg.isEmpty() || arg.any { it.isWhitespace() || it == '"' }) {
        "\"" + arg.replace("\"", "\\\"") + "\""
    } else {
        arg
    }

/**
 * 写注册表值时的数据转义。
 *
 * `reg.exe` 的命令行解析器把 `\"` 当作字面引号；而 JVM 传参时不会替我们转义内嵌引号
 * （含空格的值会被整体加引号，内层引号原样保留），于是 `"C:\x\Plume.exe" "%1"`
 * 会变成 `""C:\x\Plume.exe" "%1""` 这类 reg.exe 无法解析的形状，报「无效语法」。
 * 实测把数据里的每个 `"` 预先写成 `\"`，reg.exe 会还原成正确的引号值。
 */
private fun escapeForRegData(data: String): String = data.replace("\"", "\\\"")

/** `reg.exe` 一次调用的结果。 */
data class RegResult(val exitCode: Int, val output: String) {
    val ok: Boolean get() = exitCode == 0
}

/** 抽出来为了测试：单测用假实现，不碰真注册表。 */
fun interface RegRunner {
    fun run(args: List<String>): RegResult
}

/** 生产实现：直接调系统 `reg.exe`，带 8 秒超时（R3：安全软件可能卡住它）。 */
object SystemRegRunner : RegRunner {
    override fun run(args: List<String>): RegResult {
        return try {
            val process = ProcessBuilder(listOf("reg.exe") + args)
                .redirectErrorStream(true)
                .start()
            val bytes = process.inputStream.use { it.readBytes() }
            if (!process.waitFor(8, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                return RegResult(-1, "reg.exe 超过 8 秒未返回（可能被安全软件拦截）")
            }
            RegResult(process.exitValue(), decodeConsole(bytes).trim())
        } catch (error: Exception) {
            RegResult(-1, error.message ?: error.javaClass.simpleName)
        }
    }

    /**
     * reg.exe 重定向输出用的是**控制台代码页**（中文系统即 GBK/936），而 JDK 18+ 的
     * `defaultCharset()` 是 UTF-8：直接按默认字符集读会把「数值未设置」读成乱码，
     * 进而把「没有默认值」误判成「已有别的默认程序」。优先用 JEP 400 的 native.encoding。
     */
    private fun decodeConsole(bytes: ByteArray): String {
        val native = System.getProperty("native.encoding")
            ?.let { runCatching { Charset.forName(it) }.getOrNull() }
        for (charset in listOfNotNull(native, Charset.defaultCharset())) {
            val decoded = bytes.toString(charset)
            if (!decoded.contains('\uFFFD')) return decoded
        }
        return bytes.toString(Charsets.ISO_8859_1)
    }
}

/**
 * `.md` 文件关联（设计 D15–D18）。
 *
 * 安装版与便携版共用这一份实现：安装版由 jpackage 的 `fileAssociation(...)` 在 MSI 里写
 * 同一套键，应用内再写一遍是幂等的；便携版只能靠 `--associate`。
 * `.cmd` 只是转发器，不复制注册表命令，保证两种形态永远同源（D17）。
 */
class FileAssociationRegistrar(
    launcherExe: File,
    private val dataDir: File,
    private val preferences: Preferences = DesktopPrefs.node(),
    private val runner: RegRunner = SystemRegRunner,
    private val osName: String = System.getProperty("os.name"),
) {

    val exePath: String = launcherExe.absolutePath

    /** `"<exe>" "%1"`：关联命令用裸路径，`--open` 与裸路径两种写法都支持（D18）。 */
    val openCommand: String get() = "\"$exePath\" \"%1\""

    val iconReference: String get() = "\"$exePath\",0"

    val isSupported: Boolean = osName.lowercase().contains("win")

    /** 当前状态快照，`--status` 与关联结果都基于它。 */
    data class Status(
        val progIdInstalled: Boolean = false,
        val installedCommand: String? = null,
        val commandMatches: Boolean = false,
        val openWithRegistered: Boolean = false,
        val extensionDefault: String? = null,
        val userChoice: String? = null,
    ) {
        val fullyRegistered: Boolean
            get() = progIdInstalled && commandMatches && openWithRegistered

        /** 人话版状态，`--status` 直接打印。 */
        fun render(): String = buildString {
            appendLine("羽记文件关联状态（HKCU\\Software\\Classes）")
            appendLine("  程序路径：${if (installedCommand.isNullOrBlank()) "（未登记）" else installedCommand}")
            appendLine("  ProgID ${AssocKeys.PROG_ID}：${if (progIdInstalled) "已登记" else "未登记"}${if (progIdInstalled && !commandMatches) "（指向别的路径）" else ""}")
            appendLine("  「打开方式」列表：${if (openWithRegistered) "已包含羽记" else "未包含"}")
            append(
                "  .md 当前默认值：" + when {
                    extensionDefault.isNullOrBlank() -> "未设置（无 UserChoice 时双击会走羽记）"
                    extensionDefault == AssocKeys.PROG_ID -> "Plume.md（羽记是实际默认）"
                    else -> extensionDefault
                }
            ).appendLine()
            userChoice?.let {
                appendLine("  用户选择（UserChoice，只读）：$it → 双击实际会走这个程序")
            }
            if (!userChoice.isNullOrBlank() && userChoice != AssocKeys.PROG_ID) {
                appendLine("  提示：Windows 已记住用户选择，羽记不会去抢占；如需默认请右键 .md →「打开方式」→「选择其他应用」。")
            }
        }
    }

    /** 一次关联/反关联的执行结果。 */
    data class Outcome(
        val ok: Boolean,
        val dryRun: Boolean,
        val steps: List<RegStep>,
        val failures: List<String> = emptyList(),
        val backups: List<File> = emptyList(),
        val notes: List<String> = emptyList(),
        val status: Status? = null,
    ) {
        fun render(action: String): String = buildString {
            if (dryRun) {
                appendLine("$action：dry-run，只打印将要执行的注册表命令，不写任何键。")
            } else if (ok) {
                appendLine("$action：已完成（${steps.size} 项注册表动作）。")
            } else {
                appendLine("$action：部分失败（${failures.size}/${steps.size} 项）。")
            }
            steps.forEach { appendLine("  " + it.commandLine()) }
            if (backups.isNotEmpty()) {
                appendLine("备份：")
                backups.forEach { appendLine("  " + it.absolutePath) }
            }
            failures.forEach { appendLine("失败：" + it) }
            notes.forEach { appendLine("注意：" + it) }
            status?.let { appendLine(); append(it.render()) }
        }
    }

    // ------------------------------------------------------------------ 查询

    data class RegValue(val exists: Boolean, val type: String? = null, val data: String = "")

    private fun query(key: String, name: String? = null, recursive: Boolean = false): RegValue {
        val args = buildList {
            add("query")
            add(key)
            if (recursive) add("/s")
            if (name != null) { add("/v"); add(name) } else if (!recursive) add("/ve")
        }
        val result = runner.run(args)
        if (!result.ok) return RegValue(exists = false)
        for (line in result.output.lineSequence()) {
            val trimmed = line.trim()
            if (!trimmed.contains("    ")) continue
            // REG_NONE 的值没有数据段（`Plume.md    REG_NONE`），正则必须允许数据为空。
            val match = Regex(""".*?\s(REG_[A-Z_]+)(?:\s+(.*))?$""").find(trimmed) ?: continue
            val type = match.groupValues[1]
            val data = match.groupValues[2]
            if (data == "(value not set)") return RegValue(exists = false, type = type)
            // 本地化系统会返回「数值未设置」「値が設定されていません」之类的说明文字，
            // 它们不是值本身；REG_SZ 的未设置一律按「不存在」处理。
            if (type == "REG_SZ" && isUnsetPlaceholder(data)) return RegValue(exists = false, type = type)
            return RegValue(exists = true, type = type, data = data)
        }
        return RegValue(exists = false)
    }

    /**
     * reg.exe 在「值未设置」时输出的占位说明（随系统语言变化），不是真正的值。
     * 中文系统是「数值未设置」，英文是「(value not set)」。
     */
    private fun isUnsetPlaceholder(data: String): Boolean {
        val text = data.trim()
        if (text.isEmpty()) return true
        if (text.startsWith("(") && text.endsWith(")")) return true
        return text.contains("未设置") || text.contains("値が設定") || text.equals("not set", true)
    }

    fun status(): Status {
        val command = query(AssocKeys.PROG_ID_COMMAND_KEY)
        val progId = query(AssocKeys.PROG_ID_KEY)
        val openWith = query(AssocKeys.OPEN_WITH_PROGIDS_KEY, AssocKeys.PROG_ID)
        val extension = query(AssocKeys.EXTENSION_KEY)
        val userChoice = query(AssocKeys.USER_CHOICE_KEY, "ProgId")
        return Status(
            progIdInstalled = progId.exists || command.exists,
            installedCommand = command.data.takeIf { command.exists },
            commandMatches = command.exists && command.data.equals(openCommand, ignoreCase = true),
            openWithRegistered = openWith.exists,
            extensionDefault = extension.data.takeIf { extension.exists }?.takeIf { it.isNotBlank() },
            userChoice = userChoice.data.takeIf { userChoice.exists }?.takeIf { it.isNotBlank() },
        )
    }

    // ------------------------------------------------------------------ 计划

    /**
     * 关联计划（顺序即键表顺序）。`.md` 默认值**只在原值为空时**才写（D16），
     * 用户已经指定过别的程序就不碰。
     */
    fun planAssociate(): List<RegStep> {
        val previousDefault = status().extensionDefault
        return buildList {
            add(RegStep.AddValue(AssocKeys.PROG_ID_KEY, null, RegType.SZ, AssocKeys.PROG_DESCRIPTION))
            add(RegStep.AddValue(AssocKeys.PROG_ID_ICON_KEY, null, RegType.SZ, iconReference))
            add(RegStep.AddValue(AssocKeys.PROG_ID_COMMAND_KEY, null, RegType.SZ, openCommand))
            add(RegStep.AddValue(AssocKeys.OPEN_WITH_PROGIDS_KEY, AssocKeys.PROG_ID, RegType.NONE, ""))
            if (previousDefault.isNullOrBlank() || previousDefault == AssocKeys.PROG_ID) {
                add(RegStep.AddValue(AssocKeys.EXTENSION_KEY, null, RegType.SZ, AssocKeys.PROG_ID))
            }
            add(RegStep.AddValue(AssocKeys.APPLICATIONS_COMMAND_KEY, null, RegType.SZ, openCommand))
        }
    }

    /** 反关联计划：只删自己写的东西，不整键清空别人的（D16 卸载对称性）。 */
    fun planUnassociate(): List<RegStep> {
        val current = status()
        return buildList {
            add(RegStep.DeleteKey(AssocKeys.PROG_ID_KEY))
            add(RegStep.DeleteValue(AssocKeys.OPEN_WITH_PROGIDS_KEY, AssocKeys.PROG_ID))
            if (current.extensionDefault == AssocKeys.PROG_ID) {
                val previous = preferences.get(DesktopPrefs.KEY_ASSOC_PREV_DEFAULT, "").orEmpty()
                if (previous.isBlank()) {
                    add(RegStep.DeleteValue(AssocKeys.EXTENSION_KEY, null))
                } else {
                    add(RegStep.AddValue(AssocKeys.EXTENSION_KEY, null, RegType.SZ, previous))
                }
            }
            if (current.installedCommand != null &&
                current.installedCommand.equals(openCommand, ignoreCase = true)
            ) {
                add(RegStep.DeleteKey(AssocKeys.APPLICATIONS_KEY))
            }
        }
    }

    // ------------------------------------------------------------------ 执行

    fun associate(dryRun: Boolean): Outcome {
        if (!isSupported) return unsupported("关联")
        val previousDefault = status().extensionDefault
        val steps = planAssociate()
        if (dryRun) return Outcome(ok = true, dryRun = true, steps = steps, status = status())

        val backups = backup()
        val failures = execute(steps)
        if (failures.isEmpty()) {
            // 记下「原默认值」，反关联时才能对称还原（D16）。空串表示「原来没有默认值」。
            if (steps.any { it is RegStep.AddValue && it.key == AssocKeys.EXTENSION_KEY }) {
                val safePrevious = if (previousDefault == AssocKeys.PROG_ID) "" else previousDefault.orEmpty()
                preferences.put(DesktopPrefs.KEY_ASSOC_PREV_DEFAULT, safePrevious)
                runCatching { preferences.flush() }
            }
            refreshShell()
        }
        return Outcome(
            ok = failures.isEmpty(),
            dryRun = false,
            steps = steps,
            failures = failures,
            backups = backups,
            notes = if (failures.isEmpty()) listOf(SUCCESS_HINT) else emptyList(),
            status = status(),
        )
    }

    fun unassociate(dryRun: Boolean): Outcome {
        if (!isSupported) return unsupported("取消关联")
        val steps = planUnassociate()
        if (dryRun) return Outcome(ok = true, dryRun = true, steps = steps, status = status())

        val backups = backup()
        val failures = execute(steps)
        if (failures.isEmpty()) {
            preferences.remove(DesktopPrefs.KEY_ASSOC_PREV_DEFAULT)
            runCatching { preferences.flush() }
            refreshShell()
        }
        return Outcome(
            ok = failures.isEmpty(),
            dryRun = false,
            steps = steps,
            failures = failures,
            backups = backups,
            notes = if (failures.isEmpty()) listOf("已移除羽记的「打开方式」登记；系统默认打开程序未改动。") else emptyList(),
            status = status(),
        )
    }

    private fun execute(steps: List<RegStep>): List<String> = steps.mapNotNull { step ->
        val result = runner.run(step.args())
        if (result.ok) {
            null
        } else {
            "${step.commandLine()} → ${result.output.ifBlank { "exit ${result.exitCode}" }}"
        }
    }

    /** 注册前把要动的键导出到数据目录（§11-3），失败不阻断——只在提示里说明。 */
    private fun backup(): List<File> {
        val dir = File(dataDir, "assoc-backup").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss").format(Date())
        return listOf(
            "dot-md" to AssocKeys.EXTENSION_KEY,
            AssocKeys.PROG_ID to AssocKeys.PROG_ID_KEY,
        ).mapNotNull { (label, key) ->
            val file = File(dir, "$label-$stamp.reg")
            val result = runner.run(listOf("export", key, file.absolutePath, "/y"))
            file.takeIf { result.ok && it.isFile }
        }
    }

    /** 让资源管理器刷新图标/「打开方式」缓存，失败静默（D16）。 */
    private fun refreshShell() {
        runCatching {
            val process = ProcessBuilder("ie4uinit.exe", "-show").redirectErrorStream(true).start()
            if (!process.waitFor(3, TimeUnit.SECONDS)) process.destroyForcibly()
        }
    }

    private fun unsupported(action: String) = Outcome(
        ok = false,
        dryRun = false,
        steps = emptyList(),
        failures = listOf("$action 只在 Windows 上可用（当前系统：$osName）"),
    )

    companion object {
        /** 设计 §5.3 的提示文案，原文照抄。 */
        const val SUCCESS_HINT =
            "已登记为 Markdown 文件的打开方式；Windows 不允许程序自动抢占默认程序，" +
                "如需默认请右键 .md →「打开方式」→「选择其他应用」→ 勾选「始终使用」。"
    }
}

/**
 * 找到「用户双击时应该运行的 Plume.exe」。
 *
 * - jpackage 生成的启动器会把 `jpackage.app-path` 指到自己（安装版与便携版都成立）；
 * - `PLUME_LAUNCHER` 环境变量可用于开发期自测；
 * - 直接 `gradle run` 时进程是 `java.exe`，**拒绝**把 java.exe 写进关联——
 *   那会把用户的双击行为变成「打开一个控制台」，属于必须拦住的错误（宁可失败并说明）。
 */
object LauncherPaths {

    fun launcherExe(): File? {
        System.getenv("PLUME_LAUNCHER")?.takeIf { it.isNotBlank() }?.let { return File(it) }
        System.getProperty("jpackage.app-path")?.takeIf { it.isNotBlank() }?.let { return File(it) }
        val command = ProcessHandle.current().info().command().orElse(null) ?: return null
        val name = File(command).name.lowercase()
        if (name == "java.exe" || name == "javaw.exe" || name == "java") return null
        return File(command)
    }

    fun requireLauncher(): File? = launcherExe()?.takeIf { it.isFile }
}

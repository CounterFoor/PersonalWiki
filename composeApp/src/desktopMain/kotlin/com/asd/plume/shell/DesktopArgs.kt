package com.asd.plume.shell

/**
 * 启动参数解析（design D18）。
 *
 * 支持的形态（顺序无关，可混用）：
 * - `--open <path>` / `--open=<path>`：请求首实例打开文件；
 * - 裸路径 `C:\notes\a.md`：双击文件关联时由 jpackage 启动器透传，效果同 `--open`；
 * - `--associate` / `--unassociate` / `--status`：注册 / 注销 / 查询 `.md` 关联（CLI，不显示窗口）；
 * - `--dry-run`：与 `--associate`/`--unassociate` 连用，只打印将要执行的注册表命令；
 * - `--report <path>`：把 CLI 报告写到该文件。jpackage 启动器是 GUI 子系统、没有控制台，
 *   `scripts/associate-windows.cmd` 靠等这个文件出现来把结果显示给用户；
 * - `--version`：打印版本后退出。
 *
 * 纯函数：不碰文件系统、不读环境变量，方便单测（§9.1 `DesktopArgsTest`）。
 * 路径存在性不在这里校验：文件可能在「第二实例转发」过程中被删掉，
 * 真正的错误提示放在导入阶段（D19）。
 */
object DesktopArgs {

    /** 一次最多接受 8 个路径；多余的丢弃并记数，不静默变成「打开了一半」。 */
    const val MAX_OPEN_PATHS = 8

    data class Parsed(
        val paths: List<String> = emptyList(),
        val associate: Boolean = false,
        val unassociate: Boolean = false,
        val status: Boolean = false,
        val dryRun: Boolean = false,
        val reportPath: String? = null,
        val version: Boolean = false,
        val unknown: List<String> = emptyList(),
        val droppedPaths: Int = 0
    ) {
        /** 是否是「只做一件事就退出」的 CLI 模式（不建窗口）。 */
        val isCli: Boolean get() = associate || unassociate || status || version
    }

    fun parse(argv: Array<String>): Parsed {
        val paths = mutableListOf<String>()
        val unknown = mutableListOf<String>()
        var associate = false
        var unassociate = false
        var status = false
        var dryRun = false
        var reportPath: String? = null
        var version = false
        var dropped = 0

        fun addPath(raw: String) {
            val path = raw.trim()
            if (path.isEmpty()) return
            if (paths.size >= MAX_OPEN_PATHS) {
                dropped++
            } else if (paths.none { it == path }) {
                paths += path
            }
        }

        var i = 0
        while (i < argv.size) {
            val arg = argv[i].trim()
            when {
                arg == "--open" -> {
                    val next = argv.getOrNull(i + 1)
                    if (next != null) {
                        addPath(next)
                        i++
                    }
                }

                arg.startsWith("--open=") -> addPath(arg.removePrefix("--open="))
                arg == "--associate" -> associate = true
                arg == "--unassociate" -> unassociate = true
                arg == "--status" -> status = true
                arg == "--dry-run" || arg == "--dryrun" -> dryRun = true
                arg == "--report" -> {
                    val next = argv.getOrNull(i + 1)
                    if (next != null && next.isNotBlank()) {
                        reportPath = next.trim()
                        i++
                    }
                }

                arg.startsWith("--report=") -> reportPath = arg.removePrefix("--report=").trim().ifBlank { null }
                arg == "--version" || arg == "-v" -> version = true
                arg.isEmpty() -> Unit
                arg.startsWith("-") -> unknown += arg
                else -> addPath(arg)
            }
            i++
        }

        return Parsed(
            paths = paths.toList(),
            associate = associate,
            unassociate = unassociate,
            status = status,
            dryRun = dryRun,
            reportPath = reportPath,
            version = version,
            unknown = unknown.toList(),
            droppedPaths = dropped
        )
    }
}

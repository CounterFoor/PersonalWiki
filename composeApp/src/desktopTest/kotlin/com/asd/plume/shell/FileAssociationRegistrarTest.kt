package com.asd.plume.shell

import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.prefs.Preferences
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 注册表关联逻辑的单元测试（D15/D16）：命令必须是 `"<exe>" "%1"`、
 * 只写 HKCU\Software\Classes、`.md` 默认值只在空着时写、卸载只删自己写的东西。
 *
 * 不碰真实注册表：用一个内存假注册表验证「计划」与「执行顺序」，
 * 真机上的键表证据由手工验收（docs §9）提供。
 */
class FileAssociationRegistrarTest {

    private lateinit var dir: File
    private lateinit var prefs: Preferences
    private lateinit var exe: File
    private lateinit var registry: FakeRegistry

    @BeforeTest
    fun setUp() {
        dir = Files.createTempDirectory("plume-assoc").toFile()
        prefs = Preferences.userRoot().node("com/asd/plume-assoc-${UUID.randomUUID()}")
        exe = File(dir, "Plume.exe").apply { writeText("") }
        registry = FakeRegistry()
    }

    @AfterTest
    fun tearDown() {
        runCatching { prefs.removeNode() }
        runCatching { dir.deleteRecursively() }
    }

    private fun registrar(os: String = "Windows 10") =
        FileAssociationRegistrar(
            launcherExe = exe,
            dataDir = dir,
            preferences = prefs,
            runner = registry,
            osName = os,
        )

    private val expectedCommand get() = "\"${exe.absolutePath}\" \"%1\""

    @Test
    fun `associate plan writes exactly the documented keys`() {
        val steps = registrar().planAssociate()

        val added = steps.filterIsInstance<RegStep.AddValue>()
        assertEquals(
            listOf(
                AssocKeys.PROG_ID_KEY,
                AssocKeys.PROG_ID_ICON_KEY,
                AssocKeys.PROG_ID_COMMAND_KEY,
                AssocKeys.OPEN_WITH_PROGIDS_KEY,
                AssocKeys.EXTENSION_KEY,
                AssocKeys.APPLICATIONS_COMMAND_KEY,
            ),
            added.map { it.key },
        )
        assertEquals("Markdown 文档", added[0].data)
        assertEquals("\"${exe.absolutePath}\",0", added[1].data)
        assertEquals(expectedCommand, added[2].data)
        assertEquals(RegType.NONE, added[3].type, "OpenWithProgids 的值应为 REG_NONE")
        assertEquals("Plume.md", added[4].data, ".md 默认值只在原值为空时写")
        assertEquals(expectedCommand, added[5].data)

        // 命令里必须是可执行文件而不是 java.exe —— 否则双击会弹出控制台。
        assertTrue(added[2].data.startsWith("\""), "命令必须以引号包裹的 exe 开头：${added[2].data}")
        assertTrue(added[2].data.endsWith("\"%1\""), "命令必须以 \"%1\" 结尾：${added[2].data}")
        assertFalse(added[2].data.contains("java.exe"), "绝不能把 java.exe 写进关联")
    }

    @Test
    fun `command values reach reg exe with escaped quotes`() {
        registrar().associate(dryRun = false)

        val call = registry.calls.first { it.firstOrNull() == "add" && AssocKeys.PROG_ID_COMMAND_KEY in it }
        val data = call[call.indexOf("/d") + 1]
        val escaped = "\\\"" + exe.absolutePath + "\\\" \\\"%1\\\""
        // 真机实测：JVM 传参不给内层引号加转义，reg.exe 会把带空格的值判成「无效语法」。
        assertEquals(escaped, data, "reg.exe 的 /d 必须先写成 \\\" 再给引号")
        assertTrue(registry.has(AssocKeys.PROG_ID_COMMAND_KEY, null), "假注册表应收到该值")
    }

    @Test
    fun `associate never overrides an existing default program`() {
        registry.put(AssocKeys.EXTENSION_KEY, null, "REG_SZ", "Typora.md")

        val steps = registrar().planAssociate()

        assertFalse(
            steps.any { it is RegStep.AddValue && it.key == AssocKeys.EXTENSION_KEY },
            "用户已经指定默认程序时不能改 .md 默认值",
        )
        assertTrue(steps.any { it is RegStep.AddValue && it.key == AssocKeys.OPEN_WITH_PROGIDS_KEY })
    }

    @Test
    fun `dry run prints commands without executing anything`() {
        val outcome = registrar().associate(dryRun = true)

        assertTrue(outcome.ok)
        assertTrue(outcome.dryRun)
        // 只允许读查询（status 需要读现状），任何写动作都不行。
        assertTrue(
            registry.calls.all { it.firstOrNull() == "query" },
            "dry-run 不允许执行写注册表的命令：${registry.calls.filter { it.firstOrNull() != "query" }}",
        )
        val text = outcome.render("登记 .md 打开方式")
        assertTrue(text.contains("dry-run"), text)
        assertTrue(text.contains("reg add"), "应打印将要执行的命令：$text")
        assertTrue(text.contains(exe.absolutePath), "命令里应包含启动器路径：$text")
        assertTrue(text.contains("%1"), "命令里应包含 %1 占位符：$text")
    }

    @Test
    fun `associate records the previous default and unassociate restores it`() {
        val registrar = registrar()
        registry.put(AssocKeys.EXTENSION_KEY, null, "REG_SZ", "")
        registry.put(AssocKeys.PROG_ID_COMMAND_KEY, null, "REG_SZ", expectedCommand)

        val assoc = registrar.associate(dryRun = false)
        assertTrue(assoc.ok, assoc.failures.toString())
        assertEquals(6, registry.addCalls.size)
        assertEquals("", prefs.get(DesktopPrefs.KEY_ASSOC_PREV_DEFAULT, "missing"))
        assertTrue(assoc.backups.isNotEmpty(), "关联前应先备份 .md 与 ProgID")
        assertTrue(assoc.notes.any { it.contains("打开方式") }, assoc.notes.toString())

        // 模拟写完后系统里的状态：默认值变成 Plume.md
        registry.put(AssocKeys.EXTENSION_KEY, null, "REG_SZ", AssocKeys.PROG_ID)
        val unassoc = registrar.unassociate(dryRun = false)
        assertTrue(unassoc.ok, unassoc.failures.toString())
        assertFalse(registry.has(AssocKeys.PROG_ID_KEY), "ProgID 整棵树应删除")
        assertFalse(registry.has(AssocKeys.EXTENSION_KEY, null), "原本没有默认值时应删除该值")
        assertFalse(
            prefs.get(DesktopPrefs.KEY_ASSOC_PREV_DEFAULT, null) != null,
            "反关联后不应再留着 prevDefault",
        )
    }

    @Test
    fun `unassociate restores the user's original default program`() {
        prefs.put(DesktopPrefs.KEY_ASSOC_PREV_DEFAULT, "Typora.md")
        registry.put(AssocKeys.EXTENSION_KEY, null, "REG_SZ", AssocKeys.PROG_ID)

        val outcome = registrar().unassociate(dryRun = true)

        val restore = outcome.steps
            .filterIsInstance<RegStep.AddValue>()
            .single { it.key == AssocKeys.EXTENSION_KEY }
        assertEquals("Typora.md", restore.data, "卸载应把默认值还原成关联前的程序")
    }

    @Test
    fun `unassociate leaves other applications' registrations alone`() {
        registry.put(AssocKeys.PROG_ID_COMMAND_KEY, null, "REG_SZ", "\"C:/other/Editor.exe\" \"%1\"")
        registry.put(AssocKeys.EXTENSION_KEY, null, "REG_SZ", "Typora.md")

        val steps = registrar().planUnassociate()

        assertTrue(steps.none { it is RegStep.DeleteKey && it.key == AssocKeys.APPLICATIONS_KEY })
        assertTrue(
            steps.none { it is RegStep.DeleteValue && it.key == AssocKeys.EXTENSION_KEY },
            "默认值不是羽记时不能动它",
        )
    }

    @Test
    fun `non windows systems refuse instead of pretending`() {
        val outcome = registrar(os = "Mac OS X").associate(dryRun = false)

        assertFalse(outcome.ok)
        assertTrue(outcome.failures.single().contains("只在 Windows 上可用"), outcome.failures.toString())
        assertTrue(registry.calls.isEmpty())
    }

    @Test
    fun `status reports the installed command and user choice`() {
        registry.put(AssocKeys.PROG_ID_KEY, null, "REG_SZ", "Markdown 文档")
        registry.put(AssocKeys.PROG_ID_COMMAND_KEY, null, "REG_SZ", expectedCommand)
        registry.put(AssocKeys.OPEN_WITH_PROGIDS_KEY, "Plume.md", "REG_NONE", "")
        registry.put(AssocKeys.EXTENSION_KEY, null, "REG_SZ", AssocKeys.PROG_ID)
        registry.put(AssocKeys.USER_CHOICE_KEY, "ProgId", "REG_SZ", "AppX12345")

        val status = registrar().status()

        assertTrue(status.fullyRegistered, status.toString())
        assertEquals(expectedCommand, status.installedCommand)
        assertEquals("AppX12345", status.userChoice)
        val text = status.render()
        assertTrue(text.contains("已登记"), text)
        assertTrue(text.contains("不会去抢占"), "有 UserChoice 时应提示不抢默认：$text")
    }

    @Test
    fun `registered command with a different exe path is not treated as current`() {
        registry.put(AssocKeys.PROG_ID_COMMAND_KEY, null, "REG_SZ", "\"D:/old/Plume.exe\" \"%1\"")

        val status = registrar().status()

        assertTrue(status.progIdInstalled)
        assertFalse(status.commandMatches, "指向旧路径时应视为需要重新登记")
    }

    /**
     * 内存假注册表：只实现 `query` / `add` / `delete` / `export` 四种调用，
     * 输出格式模仿 reg.exe（四空格缩进 + `REG_XXX`），用来验证解析与计划。
     */
    private class FakeRegistry : RegRunner {
        private val values = mutableMapOf<Pair<String, String?>, Triple<String, String?, String>>()
        val calls = mutableListOf<List<String>>()
        val addCalls get() = calls.filter { it.firstOrNull() == "add" }

        fun put(key: String, name: String?, type: String, data: String) {
            values[key to name] = Triple(key, type, data)
        }

        fun has(key: String, name: String? = null): Boolean =
            if (name == null) values.keys.any { it.first == key }
            else values.containsKey(key to name)

        override fun run(args: List<String>): RegResult {
            calls += args
            return when (args.firstOrNull()) {
                "query" -> query(args)
                "add" -> {
                    val key = args[1]
                    val name = args.getOrNull(args.indexOf("/v") + 1)?.takeIf { "/v" in args }
                    val type = args.getOrNull(args.indexOf("/t") + 1) ?: "REG_SZ"
                    val data = if ("/d" in args) args.getOrNull(args.indexOf("/d") + 1).orEmpty() else ""
                    // reg.exe 会把 /d 里的 \" 还原成真实引号，假注册表同样还原，
                    // 这样 query 的输出与真机一致（否则状态比较会误判）。
                    put(key, name, type, data.replace("\\\"", "\""))
                    RegResult(0, "")
                }
                "delete" -> {
                    val key = args[1]
                    when {
                        args.getOrNull(2) == "/v" -> values.remove(key to args[3])
                        args.getOrNull(2) == "/ve" -> values.remove(key to null)
                        else -> values.keys.removeAll { it.first.startsWith(key) }
                    }
                    RegResult(0, "")
                }
                "export" -> {
                    val file = File(args[2])
                    file.writeText("Windows Registry Editor Version 5.00\n")
                    RegResult(0, "")
                }
                else -> RegResult(1, "unsupported")
            }
        }

        private fun query(args: List<String>): RegResult {
            val key = args[1]
            val valueIndex = args.indexOf("/v")
            val name = if (valueIndex >= 0) args[valueIndex + 1] else null
            val found = values[key to name] ?: return RegResult(1, "ERROR: not found")
            val label = name ?: "(Default)"
            return RegResult(0, "\n$key\n    $label    ${found.second}    ${found.third}\n\n")
        }
    }
}

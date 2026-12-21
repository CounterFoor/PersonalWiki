# Windows 桌面端适配

> 目标平台：Windows 10 / 11（x64）。同一份 `jvm("desktop")` 产物同时覆盖 macOS 与 Linux，
> 但**平台惯例**（数据目录、菜单栏、快捷键、安装包）是分别适配的，本文只写 Windows 的**平台入口与打包**。
>
> **分工**：系统托盘、关闭到托盘、单实例与 `.md` 双击转发、文件关联、窗口几何记忆、DPI、拖拽、编辑器状态栏
> 见 [windows-desktop-shell.md](windows-desktop-shell.md)（本文不再重复，只保留一句交叉引用）。

## 目标

把 Windows 从「能跑起来」提升为「像 Windows 应用」：用户不应看到点不开的菜单、找不到的数据目录、
或者一个只会弹 `~/.plume` 的开发者版本。功能清单与移动端一致（笔记 / Markdown / 插入图片 / 百科 /
知识网络 / 3D / 设置），差异只在**平台原生入口**。

## 用户可见行为

| 场景 | 行为 |
| --- | --- |
| 启动 | 自绘顶栏 `PlumeTitleBar`（40dp，`ChromePalette` 跟随主题：浅色暖沙 `#EFEAE1`、深色 `#171614`；`羽记` 品牌 + 文件 / 编辑 / 视图 / 帮助 + 最小化 / 最大化 / 关闭，2026-12-15 起替换原生标题栏与 `MenuBar`）；系统窗口标题仍为 `羽记 · 本地优先的个人知识库`，供任务栏 / Alt+Tab 使用；首次 480×820 居中，之后恢复上次位置 / 尺寸 / 最大化（几何细节见 shell 文档 §6） |
| 顶栏菜单 | 与顶栏同源（`buildChromeMenus`）：文件（新建笔记 / 保存 / 新窗口 / 设置 / 打开数据目录 / 退出）、编辑（搜索 / 返回上一页）、视图（笔记 / 信息栏 / 百科）、帮助（数据存放在哪里）；快捷键总表见 shell 文档 §3.3 |
| 快捷键 | `Ctrl+N` 新建、`Ctrl+S` 保存（桌面端保存后停留）、`Ctrl+F` 聚焦搜索、`Ctrl+1/2` 切笔记 / 百科、`Ctrl+,` 设置、`Ctrl+Q` 退出、`Ctrl+Shift+D` 打开数据目录、`Alt+←` / `Esc` 返回 |
| 数据位置 | `%APPDATA%\ASD\Plume\plume.db`（图片在同目录 `images\`）；老版本 `~/.plume` 首次启动自动搬过去 |
| 分享 | 百科页「分享本页」= 复制「标题 + 正文」到系统剪贴板（微信 / 邮件直接粘贴） |
| 插入图片 | 原生文件对话框，按图片扩展名过滤；选完复制进 `images\`，正文写 `![alt](image://<id>)` |
| 安装 | 便携版：`Plume.exe` + 内置 JRE（137 MB 目录）；MSI 安装包需 WiX 3.11（见「边界」） |

## 代码设计（文件与类型）

| 文件 | 职责 |
| --- | --- |
| `composeApp/src/commonMain/kotlin/com/asd/plume/navigation/AppCommand.kt` | `AppCommand`（Back / NewNote / Save / Search / OpenNotes / OpenWiki / OpenSettings）与 `AppCommands`（`MutableSharedFlow(extraBufferCapacity = 8)` + `tryEmit`）；桌面外壳的托盘菜单也走这条总线 |
| `composeApp/src/commonMain/kotlin/com/asd/plume/navigation/ShellBridge.kt` | 桌面外壳 → 界面的两份一次性投递：`DraftRequests`（`.md` 草稿，`replay = 1`）与 `Notices`（打开失败 / 关联结果提示）；移动端不投递时等同于不存在 |
| `composeApp/src/commonMain/kotlin/com/asd/plume/App.kt` | 收集导航类命令（Back / NewNote / 三个 Tab），`Save` / `Search` 交给对应屏幕自己处理；消费 `Notices` 与 `DraftRequests` |
| `composeApp/src/commonMain/kotlin/com/asd/plume/ui/note/NoteEditorScreen.kt` | 收到 `Save` 时走与右上角「保存」**同一个** `save()`；标题为空（`canSave=false`）不保存；可选参数 `draftTitle/draftBody/draftSource` 用于导入草稿；底部单行状态栏（字数 · 保存状态 · 来源）；桌面端保存后停留（移动端仍返回列表） |
| `composeApp/src/commonMain/kotlin/com/asd/plume/ui/notes/NotesListScreen.kt` | 持有 `FocusRequester`，收到 `Search` 时把焦点送进搜索框；卡片右键菜单（打开 / 复制标题 / 删除…）与删除二次确认 |
| `composeApp/src/desktopMain/kotlin/com/asd/plume/main.kt` | 入口：解析命令行（`DesktopArgs`）→ 单实例（`SingleInstance`）→ 建容器与 `DesktopShell` → `WindowDecoration.Undecorated()` + `Column { PlumeTitleBar; Box(weight 1f) { App; CloseRequestDialog } }` / `handleWindowKeyEvent` 兜底快捷键 / 最小尺寸随 DPI / `DropTarget`；`runCliCommand` 处理 `--status` 等 |
| `composeApp/src/desktopMain/kotlin/com/asd/plume/ui/PlumeTitleBar.kt` | 自绘顶栏与下拉菜单：`PlumeTitleBar`、`ChromeMenu` / `ChromeMenuItem`、`ChromePalette` / `chromePalette()` / `LocalChromePalette`、`TitleBarHeight = 40.dp`、`Modifier.chromeDrag`（拖拽移窗 / 双击最大化） |
| `composeApp/src/desktopMain/kotlin/com/asd/plume/platform/DesktopPaths.kt` | 三平台数据目录推导（纯函数 `dataDirPath`）+ 老目录迁移 `migrateLegacy` |
| `composeApp/src/desktopMain/kotlin/com/asd/plume/platform/DesktopShareService.kt` | 分享 = 写系统剪贴板 |
| `composeApp/src/desktopMain/kotlin/com/asd/plume/data/DesktopAppContainer.kt` | 用 `DesktopPaths.databaseFile()` 建 JDBC 驱动，先迁移后建表 |
| `composeApp/build.gradle.kts` | `nativeDistributions`：vendor / description / `modules("java.sql", "jdk.unsupported", "jdk.charsets", "jdk.localedata", "java.management")` / `windows { iconFile, menuGroup, shortcut, dirChooser, perUserInstall, upgradeUuid, fileAssociation("md", …) }` |
| `scripts/make-ico.js` | 把 `docs/branding/app-icon.png` 打成 `composeApp/icons/plume.ico`（单条 256px PNG 条目，Vista+ 支持） |

### 为什么要有 `AppCommands`

顶栏菜单点击（`PlumeTitleBar` 的 `ChromeMenu` 回调）、快捷键、托盘菜单是三条不同的触发路径，但它们要操作共享 UI 的导航栈、编辑器与搜索框。
`AppCommands` 是一个进程级事件流：桌面入口只负责 `send()`，共享 UI 自己决定怎么响应，
因此**移动端不受影响**（没有发送者，收集者空转），也避免为了 Windows 把导航逻辑写进 JVM 特有代码。

### 为什么 `onKeyEvent` 里还要再兜一层

自绘顶栏的菜单不再由 AWT 管理加速键，窗口级 `handleWindowKeyEvent` 就是 `Ctrl+N/S/F/Q/1/2/,/Shift+D` 的主入口；
焦点在 `BasicTextField` 里时（例如刚按过 `Ctrl+F`），数字键、逗号等可能先被文本框消费，`Window(onKeyEvent)` 在子组件之后收到事件，需要再兜一遍。

## 数据流

```
Windows 启动
  └─ Plume.exe（jpackage 启动器，内置 JRE）
       └─ main(args)
            ├─ DesktopArgs.parse(args)  // --open / 裸 .md 路径 / --status / --associate / --unassociate / --version
            │    └─ CLI 形态：不建窗口，转发给运行中的实例或直接处理文件关联，写 --report 后退出
            ├─ SingleInstance.acquireOrForward(...)
            │    ├─ 成为主实例：instance.lock + instance.json + 127.0.0.1 控制端口
            │    └─ 已有实例：一行 JSON 转发 OPEN / FOCUS 后退出
            └─ createDesktopShellContainer()
                 ├─ DesktopPaths.migrateLegacy(APPDATA/ASD/Plume, ~/.plume)   // 只搬一次
                 ├─ JdbcSqliteDriver(plume.db) → PlumeDb.Schema.create()（仅首启动）
                 └─ SchemaUpgrade.ensure()（补 topic / topic_id 列）
            └─ DesktopShell（托盘 / 关闭语义 / 窗口几何 / 拖拽 / 待打开草稿）
                 └─ Window（Undecorated）+ PlumeTitleBar + App(container)
                      ├─ 顶栏菜单、快捷键 → AppCommands.send(...) / 窗口动作（最小化 · 最大化 · 关闭）
                      ├─ 命令落到 App（导航）/ NotesListScreen（搜索）/ NoteEditorScreen（保存）
                      └─ 第二实例或拖入的 .md → DraftRequests.deliver → 编辑器里出现未保存草稿
```

## 边界与未实现

外壳（托盘、单实例转发、文件关联）的完整时序见 [windows-desktop-shell.md](windows-desktop-shell.md) 第 4 节。

- **MSI 安装包需要 WiX 3.11**：Compose Gradle 插件默认从 GitHub 下载 `wix311-binaries.zip`，
  本机到 `github.com:443` 超时，`packageMsi` 目前不可用。已验证的交付形态是**便携版**
  （`createDistributable` 产物：`Plume.exe` + `runtime/` + `app/`，共 137 MB）。
  - 有 WiX 的机器：安装 WiX 3.11 → 设 `WIX_PATH`（或安装到默认路径）→ `./gradlew :composeApp:packageMsi`。
  - 仅出便携版：`WIX_PATH` 指向任一已存在目录，并加 `-Pcompose.desktop.application.downloadWix=false`
    （插件对 app-image 不需要 WiX，只是要求该属性非空）。
- **jlink 模块**：SQLDelight JDBC 驱动依赖 `java.sql`，默认 runtime image 不含，缺了会
  `NoClassDefFoundError: java/sql/DriverManager`（便携版表现为闪退）。已在
  `nativeDistributions.modules(...)` 显式加入；读取 GBK 编码的 `.md` 还依赖
  `jdk.charsets` / `jdk.localedata`（非 UTF-8 文本的解码回退），同样显式加入。
- 已由桌面外壳补上（外壳已通过验收：t9 / t10，208 tests；边界见 [windows-desktop-shell.md](windows-desktop-shell.md) §10.1）：
  系统托盘与关闭到托盘、单实例与 `.md` 双击转发、文件关联、窗口几何记忆、DPI、拖拽打开。
- 仍未做：自动更新、Windows 通知；多窗口已于 2026-12-15 实现（`Ctrl+Shift+N`，见 [desktop-workspace.md](desktop-workspace.md)）；账号 / 云同步仍与移动端一致地不接入。
- macOS / Linux 走同一套代码（目录、剪贴板分享、菜单栏），但**未在真机验证**；
  托盘等外壳能力在 macOS / Linux 上未适配。

## 验证方式

1. **单元测试**：`./gradlew :composeApp:desktopTest` 覆盖平台路径推导、`AppCommands` 行为与外壳
   （`composeApp/src/desktopTest/kotlin/com/asd/plume/shell/` 下 10 个测试类）；
   `DesktopPathsTest` 覆盖 Windows（有 / 无 `APPDATA`）、macOS、Linux 三种路径推导，
   以及「老库只迁移一次、不覆盖新库」。用例总数与最近一次运行结果见
   [windows-desktop-shell.md](windows-desktop-shell.md) 第 9.1 节（复验通过：208 tests / 0 failures）。
2. **便携版**：`./gradlew :composeApp:createDistributable -Pcompose.desktop.application.downloadWix=false`
   （`WIX_PATH` 指向已有目录）→ 运行 `composeApp/build/compose/binaries/main/app/Plume/Plume.exe`。
3. **人工走查（Windows 11，已完成）**：
   - 顶栏与菜单 `文件 / 编辑 / 视图 / 帮助` 可见（2026-12-15 前为原生标题栏与 AWT 菜单；之后改为自绘 `PlumeTitleBar`，截图见 [desktop-workspace.md](desktop-workspace.md)）；
   - 笔记列表读到迁移后的库（3 条笔记，与 `~/.plume` 一致）；
   - `Ctrl+N` → 「新建笔记」；`Esc` → 回到列表；`Ctrl+2` → 百科；`Ctrl+F` → 搜索框出现光标；
   - `%APPDATA%\ASD\Plume\plume.db` 出现且大小与老库一致。
   - 截图：`docs/screenshots/windows-app-notes.png`、`docs/screenshots/windows-app-wiki.png`。
4. **外壳相关的走查**（托盘、关闭三态、`.md` 转发、文件关联、几何与 DPI）见
   [windows-desktop-shell.md](windows-desktop-shell.md) 第 9.2 节。

## 2026-12-18 顶栏 v6（VSCode 风格）

- `PlumeTitleBar` 高 40dp；左起 logo（纯图标，可拖拽）、5 个菜单按钮（文件 / 编辑 / 视图 / 知识 / 帮助），窗口三钮在右。菜单项带左侧对勾列（`ChromeMenuItem.checked: Boolean?`，用于「信息栏」开关）、右侧快捷键与危险项（退出红字）。
- `buildChromeMenus`：文件（新建笔记 Ctrl+N / 保存 Ctrl+S / 关闭标签页 Ctrl+W / 新窗口 Ctrl+Shift+N / 设置 Ctrl+, / 打开数据目录 Ctrl+Shift+D / 退出 Ctrl+Q）、编辑（搜索 Ctrl+F / 返回到上一页 Alt+←）、视图（切换侧栏 Ctrl+B / 笔记 Ctrl+1 / 百科 Ctrl+2 / 资料库 Ctrl+3 / 信息栏 Ctrl+I）、知识（引用图谱 Ctrl+Shift+G / 结构体检 Ctrl+Shift+M / 3D 知识网络）、帮助（数据存放在哪里 Ctrl+Shift+D）。
- 顶部品牌字删除后，侧栏顶部换成「＋ 新建笔记」按钮（v7 起为白纸卡样式，不再是靛蓝实心块；折叠键在其右）。
- 菜单、窗口标题随界面语言切换。
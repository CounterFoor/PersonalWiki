# Windows 桌面端适配

> 目标平台：Windows 10 / 11（x64）。同一份 `jvm("desktop")` 产物同时覆盖 macOS 与 Linux，
> 但**平台惯例**（数据目录、菜单栏、快捷键、安装包）是分别适配的，本文只写 Windows 相关部分。

## 目标

把 Windows 从「能跑起来」提升为「像 Windows 应用」：用户不应看到点不开的菜单、找不到的数据目录、
或者一个只会弹 `~/.plume` 的开发者版本。功能清单与移动端一致（笔记 / Markdown / 插入图片 / 百科 /
知识网络 / 3D / 设置），差异只在**平台原生入口**。

## 用户可见行为

| 场景 | 行为 |
| --- | --- |
| 启动 | 标题栏 `羽记 · 本地优先的个人知识库`；窗口 480×820，最小 380×560；尺寸重启后保留 |
| 菜单栏 | 文件（新建笔记 / 保存 / 设置 / 打开数据目录 / 退出）、编辑（搜索 / 返回上一页）、视图（笔记 / 百科）、帮助（数据存放在哪里） |
| 快捷键 | `Ctrl+N` 新建、`Ctrl+S` 保存、`Ctrl+F` 聚焦搜索、`Ctrl+1/2` 切笔记 / 百科、`Ctrl+,` 设置、`Alt+←` / `Esc` 返回 |
| 数据位置 | `%APPDATA%\ASD\Plume\plume.db`（图片在同目录 `images\`）；老版本 `~/.plume` 首次启动自动搬过去 |
| 分享 | 百科页「分享本页」= 复制「标题 + 正文」到系统剪贴板（微信 / 邮件直接粘贴） |
| 插入图片 | 原生文件对话框，按图片扩展名过滤；选完复制进 `images\`，正文写 `![alt](image://<id>)` |
| 安装 | 便携版：`Plume.exe` + 内置 JRE（137 MB 目录）；MSI 安装包需 WiX 3.11（见「边界」） |

## 代码设计（文件与类型）

| 文件 | 职责 |
| --- | --- |
| `composeApp/src/commonMain/kotlin/com/asd/plume/navigation/AppCommand.kt` | `AppCommand`（Back / NewNote / Save / Search / OpenNotes / OpenWiki / OpenSettings）与 `AppCommands`（`MutableSharedFlow(extraBufferCapacity = 8)` + `tryEmit`） |
| `composeApp/src/commonMain/kotlin/com/asd/plume/App.kt` | 收集导航类命令（Back / NewNote / 三个 Tab），`Save` / `Search` 交给对应屏幕自己处理 |
| `composeApp/src/commonMain/kotlin/com/asd/plume/ui/notes/NotesListScreen.kt` | 持有 `FocusRequester`，收到 `Search` 时把焦点送进搜索框 |
| `composeApp/src/commonMain/kotlin/com/asd/plume/ui/note/NoteEditorScreen.kt` | 收到 `Save` 时走与右上角「保存」**同一个** `save()`；标题为空（`canSave=false`）不保存 |
| `composeApp/src/desktopMain/kotlin/com/asd/plume/main.kt` | 原生 `MenuBar`、`Window(onKeyEvent)` 兜底快捷键、窗口最小尺寸、尺寸记忆（`java.util.prefs`）、`打开数据目录` |
| `composeApp/src/desktopMain/kotlin/com/asd/plume/platform/DesktopPaths.kt` | 三平台数据目录推导（纯函数 `dataDirPath`）+ 老目录迁移 `migrateLegacy` |
| `composeApp/src/desktopMain/kotlin/com/asd/plume/platform/DesktopShareService.kt` | 分享 = 写系统剪贴板 |
| `composeApp/src/desktopMain/kotlin/com/asd/plume/data/DesktopAppContainer.kt` | 用 `DesktopPaths.databaseFile()` 建 JDBC 驱动，先迁移后建表 |
| `composeApp/build.gradle.kts` | `nativeDistributions`：vendor / description / `modules("java.sql", "jdk.unsupported")` / `windows { iconFile, menuGroup, shortcut, dirChooser, perUserInstall, upgradeUuid }` |
| `.tools/make-ico.js` | 把 `docs/branding/app-icon.png` 打成 `composeApp/icons/plume.ico`（单条 256px PNG 条目，Vista+ 支持） |

### 为什么要有 `AppCommands`

菜单栏与快捷键在 AWT 线程触发，但它们要操作共享 UI 的导航栈、编辑器与搜索框。
`AppCommands` 是一个进程级事件流：桌面入口只负责 `send()`，共享 UI 自己决定怎么响应，
因此**移动端不受影响**（没有发送者，收集者空转），也避免为了 Windows 把导航逻辑写进 JVM 特有代码。

### 为什么 `onKeyEvent` 里还要再兜一层

菜单项的 `KeyShortcut` 由 AWT 菜单系统处理，`Ctrl+N` 在无输入焦点时可用；
但焦点在 `BasicTextField` 里时（例如刚按过 `Ctrl+F`），数字键与逗号可能先被文本框消费，
`Ctrl+1/2`、`Ctrl+,` 就不生效。`Window(onKeyEvent)` 在子组件之后收到事件，作为兜底再处理一遍。

## 数据流

```
Windows 启动
  └─ Plume.exe（jpackage 启动器，内置 JRE）
       └─ main() → createDesktopAppContainer()
            ├─ DesktopPaths.migrateLegacy(%APPDATA%\ASD\Plume, ~/.plume)   // 只搬一次
            ├─ JdbcSqliteDriver(plume.db) → PlumeDb.Schema.create()（仅首启动）
            └─ SchemaUpgrade.ensure()（补 topic / topic_id 列）
       └─ Window + MenuBar + App(container)
            ├─ 菜单/快捷键 → AppCommands.send(...)
            └─ 命令落到 App（导航）/ NotesListScreen（搜索）/ NoteEditorScreen（保存）
```

## 边界与未实现

- **MSI 安装包需要 WiX 3.11**：Compose Gradle 插件默认从 GitHub 下载 `wix311-binaries.zip`，
  本机到 `github.com:443` 超时，`packageMsi` 目前不可用。已验证的交付形态是**便携版**
  （`createDistributable` 产物：`Plume.exe` + `runtime/` + `app/`，共 137 MB）。
  - 有 WiX 的机器：安装 WiX 3.11 → 设 `WIX_PATH`（或安装到默认路径）→ `./gradlew :composeApp:packageMsi`。
  - 仅出便携版：`WIX_PATH` 指向任一已存在目录，并加 `-Pcompose.desktop.application.downloadWix=false`
    （插件对 app-image 不需要 WiX，只是要求该属性非空）。
- **jlink 模块**：SQLDelight JDBC 驱动依赖 `java.sql`，默认 runtime image 不含，缺了会
  `NoClassDefFoundError: java/sql/DriverManager`（便携版表现为闪退）。已在
  `nativeDistributions.modules(...)` 显式加入。
- 未做：系统托盘、文件关联（`.md` 双击打开）、自动更新、Windows 通知、多窗口；
  账号 / 云同步仍与移动端一致地不接入。
- macOS / Linux 走同一套代码（目录、剪贴板分享、菜单栏），但**未在真机验证**。

## 验证方式

1. **单元测试**：`./gradlew :composeApp:desktopTest` → 106 个用例全绿，
   其中 `DesktopPathsTest` 覆盖 Windows（有 / 无 `APPDATA`）、macOS、Linux 三种路径推导，
   以及「老库只迁移一次、不覆盖新库」。
2. **便携版**：`./gradlew :composeApp:createDistributable -Pcompose.desktop.application.downloadWix=false`
   （`WIX_PATH` 指向已有目录）→ 运行 `composeApp/build/compose/binaries/main/app/Plume/Plume.exe`。
3. **人工走查（Windows 11，已完成）**：
   - 标题栏与原生菜单 `文件 / 编辑 / 视图 / 帮助` 可见；
   - 笔记列表读到迁移后的库（3 条笔记，与 `~/.plume` 一致）；
   - `Ctrl+N` → 「新建笔记」；`Esc` → 回到列表；`Ctrl+2` → 百科；`Ctrl+F` → 搜索框出现光标；
   - `%APPDATA%\ASD\Plume\plume.db` 出现且大小与老库一致。
   - 截图：`docs/screenshots/windows-app-notes.png`、`docs/screenshots/windows-app-wiki.png`。

# Windows 桌面外壳：托盘、关闭语义、单实例与文件关联

> **状态**：**已实现并通过验收**（t9 / t10 复验，2026-12-03）。三端构建与 `desktopTest` 全绿（**208 tests / 0 failures**），
> 单实例转发、关闭三态、文件关联注册与回滚、越界窗口几何、GBK 解码均在真机复跑通过；§10.1 的四条限制仍然成立（是边界，不是缺陷）。
> **日期**：2026-12-02 设计 ｜ 2026-12-03 同步实现与验收（t6 / t9 / t10） ｜ **范围**：Windows 10 / 11（x64）
> **关系**：本文是 [windows-desktop.md](windows-desktop.md) 的续篇。后者已落地数据目录、原生菜单栏、快捷键、jpackage 打包；
> 本文写「让羽记像一个正常 Windows 程序」的**外壳行为**。两份文档的分工：`windows-desktop.md` 只讲**平台入口与打包**（菜单栏、快捷键、数据目录、安装），
> **托盘 / 关闭语义 / 单实例 / 文件关联 / 窗口几何 / 拖拽 / 状态栏**一律以本文为准，那边只放一句交叉引用。
> **实现约束**：只用 JDK 21 与 Compose Multiplatform 1.12.2 的**公开 API**；桌面专有代码全部在 `desktopMain`，
> `commonMain` 只增加了草稿通道（`ShellBridge.kt`）、编辑器可选参数与状态栏、卡片右键菜单、`isDesktopPlatform` 这几个「界面参数」，保证 Android / iOS / 鸿蒙构建不受影响。
> **2026-12-15 更新**：窗口改为 `WindowDecoration.Undecorated()` + 自绘顶栏 `PlumeTitleBar`，AWT `MenuBar` 已删除；菜单、窗口三钮、拖拽移窗、双击最大化都由应用接管（见 D34）。下文凡写「菜单栏 / 原生菜单」处，菜单项与动作仍成立，只是承载从 AWT 换成了自绘顶栏；托盘、单实例、关联、几何等结论不变。
> **与文档约定的对应**：目标见 §2，用户可见行为见 §3，代码设计（文件与类型）见 §4.1 与 §6，数据流见 §4.2–4.5 的四张图，
> 边界与未实现见 §10（含「已知限制」），验证方式见 §9；§5（决策）、§7（阶段状态）、§8（风险）是本篇额外要求的内容。

---

## 0. 一句话方案

启动时先抢**数据目录里的文件锁**；抢到的人在本机回环地址开一个带 token 的控制端口，把端口写进 `instance.json`，然后正常起窗口与托盘。
抢不到的人把「打开某个 `.md` / 聚焦窗口 / 登记关联」通过该端口**转交**给首实例，自己立刻退出。点窗口 X 时按「询问 / 最小化到托盘 / 直接退出」三态处理，
托盘「退出」是唯一的真退出通道。`.md` 关联由应用自己写 HKCU（**不改默认程序**），双击进来的文件一律作为**未保存草稿**落进笔记编辑器。
窗口几何用 AWT 像素 `bounds` 存储、按屏幕工作区校验后恢复；拖入 `.md` 与第二实例转发走同一条打开通道。

---

## 1. 现状与实现落点（代码事实）

设计阶段的事实表（`main.kt` 无参数、点 X 即退出、只记宽高、最小尺寸写死 380×560、设置只存内存……）已由本期实现改写，逐条结论如下：

| 原现状 | 位置（原） | 现在的实现 |
| --- | --- | --- |
| 单窗口单入口，`fun main()` 无参数 | `composeApp/src/desktopMain/kotlin/com/asd/plume/main.kt` | `main(args)` 先解析 `DesktopArgs`（裸路径 / `--open` / CLI），见 §4.2 |
| 点 X 即存尺寸然后真退出 | `main.kt`（原 `onCloseRequest`） | 改由 `DesktopShell.onCloseRequest()` 按 `ClosePolicy` 三态处理，见 §4.5 |
| 只记宽高，不记位置/最大化；clamp 用 `Toolkit.screenSize` | `main.kt`（原 `WindowPrefs`） | `WindowGeometry` + `DesktopPrefs`：像素 bounds、工作区校验、最大化标志，见 §6.1/§6.2 |
| 最小尺寸 380×560 直接按像素写死 | `main.kt`（原固定值） | `WindowGeometry.minSizeFor(scale)`，启动与跨屏时重算，见 §6.2 |
| 菜单 `文件/编辑/视图/帮助` + 兜底快捷键 | `main.kt` | 菜单项与快捷键一一对应，新增 `Ctrl+Q`、`Ctrl+Shift+D`，见 §3.3 |
| 应用级命令总线 `AppCommands` | `composeApp/src/commonMain/kotlin/com/asd/plume/navigation/AppCommand.kt`、`App.kt` | 托盘「新建笔记 / 打开百科」仍翻译成 `AppCommand`，不另造命令 |
| 编辑器保存后 `onDone()` 返回列表 | `composeApp/src/commonMain/kotlin/com/asd/plume/ui/note/NoteEditorScreen.kt` | 桌面端保存后**停留**（`isDesktopPlatform` 分支），`workingId` 承接首次保存的 id |
| 页面参数只有 `noteId` | `composeApp/src/commonMain/kotlin/com/asd/plume/navigation/Navigator.kt` | `Screen.NoteEditor` 不变；草稿通过 `NoteEditorScreen(draftTitle/draftBody/draftSource)` 与 `DraftRequests` 通道进入 |
| 设置只存内存（`AppSettings`） | `composeApp/src/commonMain/kotlin/com/asd/plume/settings/AppSettings.kt` | 桌面行为配置落在 `java.util.prefs`（`DesktopPrefs`），不进 `AppSettings`，见 §6.1 |
| 打包 per-user、固定 `upgradeUuid`、图标 `icons/plume.ico` | `composeApp/build.gradle.kts` | 增加 `fileAssociation(...)` 与 jlink 模块 `java.sql/jdk.charsets/jdk.localedata/java.management`，见 §6.4 |
| `plume.ico` 是单条 256×256 PNG 条目；`ImageIO` 读不了 ICO | `scripts/make-ico.js` | 托盘图标改用 `composeApp/src/desktopMain/resources/icon.png` 运行时缩放，见 D1 |
| 空状态已存在；卡片删除无二次确认 | `composeApp/src/commonMain/kotlin/com/asd/plume/ui/notes/NotesListScreen.kt` | 删除改为二次确认 `AlertDialog`，卡片加右键菜单，见 §3.5 |
| MSI 需 WiX 3.11，本机未验证 | `windows-desktop.md` | 关联能力不依赖 MSI；安装版声明与便携版 CLI 约定同一 ProgID（安装器键位未核对，见 §10.1） |

**结论**：`main.kt` 现在只剩装配（解析参数 → 单实例 → 建容器 → `application { }` → 托盘 → 窗口 → 菜单），
外壳逻辑全部下沉到 `composeApp/src/desktopMain/kotlin/com/asd/plume/shell/`（下称 `shell/`）。

---

## 2. 目标与非目标

### 2.1 目标（每条都可验收）

1. **关窗不丢工作**：点 X 时用户能选择「最小化到托盘」或「直接退出」，可记住；托盘「退出」一定真退出。
2. **像正常软件一样被文件打开**：资源管理器里双击 `.md` 能打开羽记；羽记已在运行时打开的是**同一个窗口**，不是第二个进程。
3. **窗口几何可记忆**：尺寸、位置、最大化状态跨重启恢复，且换屏 / 断开显示器 / 改 DPI 后不会把窗口丢到屏幕外。
4. **Win10 能干**：全部行为不依赖 Win11 专属能力（API 面见 D21 与 §3.6）。
5. **PC 交互范式补齐**：菜单与快捷键一一对应、右键上下文菜单、拖拽 `.md` 入窗、单行状态栏、删除二次确认。

### 2.2 非目标（明确不做，避免范围蔓延）

- macOS / Linux 托盘（非 Windows 平台**关闭即退出**，保持现状）。
- 自动更新、Windows 通知（Toast / 气泡，托盘「已隐藏到托盘」提示是一次性气泡，属系统托盘 API，不是 Toast）、任务栏徽标（badge）。
- 多窗口 / 标签页式窗口。
- `.md` 文件**双向同步**（改文件回写磁盘、改笔记写文件）；本期只做「导入为草稿」。
- Mica / Acrylic、窗口圆角等需要 JNA / 未公开 API 的视觉增强（标题栏外观 2026-12-15 起改由 Compose 自绘，见 D34）。
- 账号、云同步、遥测。

---

## 3. 用户可见行为

### 3.1 启动与单实例

| 场景 | 行为 |
| --- | --- |
| 启动（无参数） | 恢复上次窗口位置 / 尺寸 / 最大化；显示笔记列表；首次启动 480×820 居中 |
| 启动带 `.md` 路径或 `--open <路径>` | 启动后直接进编辑器，打开为**未保存草稿**；状态栏显示「来自 <文件名>」 |
| 羽记已在运行，再双击 `.md` | 已有窗口被唤出（从托盘恢复）并在其中打开草稿，第二进程 <2s 内退出（成功退出码 0）、无窗口闪现 |
| 转发失败（文件不存在 / 编码失败 / 被拒） | 第二实例**不弹窗**，只把一行原因写到 stderr 后以退出码 2 退出；首实例用横幅提示（§4.6） |
| 第二实例卡在启动期 / 首实例无响应 | 弹提示对话框：重试 / 告知如何在任务管理器结束它（附 PID 与数据目录）/ 取消（见 §4.3 表） |
| 两个 Windows 会话（RDP + 控制台）各开一次 | 第二次提示「另一个羽记运行在不同的 Windows 会话中」，**不转发**（D14） |

### 3.2 托盘

| 场景 | 行为 |
| --- | --- |
| 托盘图标 | 任务栏通知区域出现羽记图标（悬停提示「羽记 · 本地优先的个人知识库」）；Win10 / Win11 默认收在 `^` 溢出面板里 |
| 左键单击 / 双击 | 显示并聚焦主窗口（幂等，不会开第二个窗口） |
| 右键 | 弹出菜单：**显示主窗口** / **新建笔记** / **打开百科** / **打开数据目录** / ─── / **退出** |
| 关闭到托盘后首次 | 系统托盘气泡：「羽记仍在后台运行：双击托盘图标可重新打开，右键可退出。」（只提示一次） |
| 托盘不可用（`SystemTray.isSupported()==false` 或注册抛异常） | 不显示托盘；关闭窗口 = 直接退出（D4），不会把窗口藏起来 |

### 3.3 菜单与快捷键总表

顶栏菜单四组（2026-12-15 前是 AWT `MenuBar`，之后是自绘 `PlumeTitleBar` 的下拉面板），每一项都显示加速键；菜单、快捷键、托盘三处走同一条路径。

| 组 | 菜单项 | 快捷键 | 动作 |
| --- | --- | --- | --- |
| 文件 | 新建笔记 | `Ctrl+N` | `AppCommand.NewNote`（等同底部 + 按钮） |
| 文件 | 保存 | `Ctrl+S` | `AppCommand.Save`（编辑器里标题非空才保存；桌面端保存后**停留**） |
| 文件 | 设置 | `Ctrl+,` | `AppCommand.OpenSettings` |
| 文件 | 打开数据目录 | `Ctrl+Shift+D` | `DesktopShell.openDataFolder()` → 资源管理器打开 `%APPDATA%\ASD\Plume` |
| 文件 | 退出 | `Ctrl+Q` | `DesktopShell.quitApp()`（**唯一**真退出通道） |
| 编辑 | 搜索 | `Ctrl+F` | `AppCommand.Search`（笔记列表聚焦搜索框） |
| 编辑 | 返回到上一页 | `Alt+←` | `AppCommand.Back` |
| 视图 | 笔记 | `Ctrl+1` | `AppCommand.OpenNotes` |
| 视图 | 百科 | `Ctrl+2` | `AppCommand.OpenWiki` |
| 帮助 | 数据存放在哪里 | `Ctrl+Shift+D` | 同「打开数据目录」（帮助里给同一入口，方便找不到数据的人） |

窗口级 `handleWindowKeyEvent`（`Window(onKeyEvent)`，在子组件之后收到事件，防文本框吃掉按键；自绘顶栏后它同时承担 `Ctrl+N/S/F/Q/1/2/,/Shift+D` 的主入口）：`Esc`、`Alt+←`、`Ctrl+1`、`Ctrl+2`、`Ctrl+,`。
**没有** `Ctrl+O`（打开文件对话框）与 `F1`：设计阶段列入候选，实现时未做，见 §10。

托盘菜单五项没有快捷键；「新建笔记 / 打开百科」在显示窗口后投递对应的 `AppCommand`。

### 3.4 关闭语义三态

| 场景 | 行为 |
| --- | --- |
| 点 X，偏好 `ask`（默认） | 窗口内浮出「关闭羽记」对话框：说明「最小化到系统托盘，还是完全退出？」+ 复选框「记住我的选择」；按钮 **取消** / **退出** / **最小化到托盘**（右侧蓝色主按钮） |
| 勾选「记住我的选择」后选最小化 | 写 `close.behavior=minimize`；窗口隐藏、进程与数据库连接保留、任务栏按钮消失 |
| 勾选「记住我的选择」后选退出 | 写 `close.behavior=quit`；走 `quitApp()` |
| 已记住 `minimize` 再点 X | 直接隐藏到托盘 |
| 已记住 `quit` 再点 X | 直接退出 |
| 托盘不可用 | 无论偏好如何都直接退出（对话框也不会出现） |
| 对话框里点「取消」/ `Esc` | 关掉对话框，窗口保持可见 |

行为实现为纯函数 `ClosePolicy.decide(behavior, trayAvailable) → Ask / Minimize / Quit`，见 §4.5 状态机。

### 3.5 编辑与列表（PC 范式）

| 场景 | 行为 |
| --- | --- |
| 编辑器底部状态栏 | 单行：**字数** · **保存状态**（「尚未保存」/「已载入本地数据库」/「已保存」）·「来自 <文件名>」（导入草稿时，长路径中间省略） |
| `Ctrl+S` / 保存按钮 | 桌面端保存成功后**停留**在编辑器并提示「已保存」；移动端与鸿蒙仍返回列表（平台差异见 D10 与 §11 决议 2） |
| 新建笔记第一次保存 | 标题从「新建笔记」变「编辑笔记」，保存后不重复插入（id 提升为页面内状态） |
| 笔记卡片删除（垃圾桶图标） | 先弹「删除这条笔记？」「「标题」将从本地数据库删除，无法撤销。」→ 删除 / 取消 |
| 笔记卡片右键 | 上下文菜单：**打开** / **复制标题** / **删除…**（删除同样走二次确认） |
| 拖入文件 | 只接受真实存在的 `.md` / `.markdown` / `.mdown` / `.mkd`；多个文件按顺序打开，超过 8 个只取前 8；拖入非 Markdown 给一次性提示「只支持拖入 Markdown 文件（.md）」，不弹窗 |

### 3.6 Win10 兼容清单（实现口径）

| 项 | 实现 | 依据 |
| --- | --- | --- |
| 字节码目标 | `jvmTarget = JVM_17`（`composeApp/build.gradle.kts`），只用 JVM 17 可用的 API | D21 |
| 托盘 | `java.awt.SystemTray`（JDK 6+） | D1–D4 |
| 单实例 | `FileChannel.tryLock()` + `ServerSocket(0, 8, 127.0.0.1)`（JDK 1.4+） | D11 |
| 进程诊断 | `ProcessHandle.current().pid()`（JDK 9+） | D13 |
| 几何与 DPI | `GraphicsDevice.getDefaultConfiguration().bounds` + `Toolkit.getScreenInsets` + `ComponentListener`，不用 Compose Dp 位置 | D22 |
| 编码回退 | `native.encoding` → `defaultCharset`（非 UTF-8 时）→ `GB18030`；JEP 400 使 JDK 18+ 的 `defaultCharset` 恒为 UTF-8，不能直接当 ANSI 代码页 | D20 |
| 注册表 | `reg.exe add/delete/query/export`（`ProcessBuilder`），不写 `UserChoice` | D15/D16 |
| **明确不用** | Mica / Acrylic、`DwmSetWindowAttribute`、任务栏 badge、Toast 通知、AppUserModelID 注册 | D21（`desktopMain` 与 `commonMain` 中 grep 为空） |
| 标题栏外观 | 2026-12-15 前不做（系统决定）；之后由自绘 `PlumeTitleBar` 接管；v5 起 `ChromePalette` 跟随主题（浅色暖沙 `#EFEAE1`、深色 `#171614`） | D34 |

**AWT `FileDialog` 的已知行为**（现有「插入图片」走原生对话框时适用；本期**没有新增**文件打开对话框，`Ctrl+O` 未实现）：

1. 模态，必须传 owner（Compose 的 `window`），否则可能出现在主窗后面。
2. `setFilenameFilter` 在 Windows 上**不生效**（JDK 已知行为）；过滤只能靠预填文件名或选完自行校验扩展名。
3. `setMultipleMode(true)` 可用，`files` 返回多选结果。
4. `setDirectory` 只在目录存在时生效，否则**静默忽略**并回落到系统上次目录 → 必须先校验再设。
5. 返回值要在 UI 线程拼 `directory + file`，并校验文件仍存在（对话框开着时文件可能被删 / 改名）。
6. 不支持深色模式，外观与现代 Win11 对话框不同 —— 可用，不美化。
7. 125% / 150% 下由系统缩放，不会糊；尺寸不受 Compose 密度影响。
8. 会阻塞 AWT 事件线程（Compose 主线程即 EDT）；不要从 IO 协程里弹。

---

## 4. 架构与流程（实现）

### 4.1 组件与职责

外壳代码集中在 `composeApp/src/desktopMain/kotlin/com/asd/plume/shell/`，托盘图标加载在 `composeApp/src/desktopMain/kotlin/com/asd/plume/platform/DesktopTray.kt`，
共享的草稿通道在 `composeApp/src/commonMain/kotlin/com/asd/plume/navigation/ShellBridge.kt`。

| 组件 | 文件 | 职责 | 依赖 / 可测性 |
| --- | --- | --- | --- |
| `DesktopShell` | `shell/DesktopShell.kt` | 编排：接窗口、装托盘、关闭三态、唯一 `quitApp()`、待打开队列、拖拽入口、关联转发、几何存取 | AWT + 下列全部；`DesktopShellTest` 用假容器 |
| `DesktopArgs` | `shell/DesktopArgs.kt` | argv 纯函数解析：`--open`、裸路径、`--associate/--unassociate/--status/--dry-run/--report/--version` | 纯函数，`DesktopArgsTest` |
| `SingleInstance` | `shell/SingleInstance.kt` | `FileLock` 互斥、回环 `ServerSocket`、`instance.json` 原子读写、启动期/无响应分类、转发 | JDK NIO；`SingleInstanceTest` 真起两个实例 |
| `ControlProtocol` | `shell/ControlProtocol.kt` | 单行扁平 JSON 编解码 + token / 版本 / op 校验（手写，不用序列化框架） | 纯函数，`ControlProtocolTest` |
| `ClosePolicy` | `shell/ClosePolicy.kt` | `(behavior, trayAvailable) → Ask/Minimize/Quit` | 纯函数，`ClosePolicyTest` |
| `CloseRequestDialog` | `shell/CloseRequestDialog.kt` | Material3 `AlertDialog`：按钮「取消」/「退出」/「最小化到托盘」+「记住我的选择」 | Compose |
| `TrayController` | `shell/TrayController.kt` | 托盘安装/移除、五项菜单、单击激活、一次性提示气泡；`Actions` 接口把回调收口 | AWT |
| `DesktopTray` | `platform/DesktopTray.kt` | `SystemTray.isSupported()` 检测、从 `icon.png` 双三次缩放到托盘尺寸、异常转为「无托盘」 | AWT |
| `WindowGeometry` | `shell/WindowGeometry.kt` | 像素 bounds 校验：可见度 <25% 回落主屏、宽高 ≤ 工作区 90%、最小尺寸随 scale 换算 | 纯函数（屏信息由调用方传入），`WindowGeometryTest` |
| `DesktopPrefs` | `shell/DesktopPrefs.kt` | prefs 键集中（几何、关闭行为、关联原默认值、上次目录），沿用 `com.asd.plume` 节点以兼容旧键 | `java.util.prefs`，`DesktopPrefsTest` |
| `MarkdownImport` | `shell/MarkdownImport.kt` | 文件 → 草稿：`.md` 过滤、8 MB 上限、BOM / UTF-8 / `native.encoding` / `GB18030` 回退、标题推导；`DraftImporter` 进程内去重 | 纯函数，`MarkdownImportTest` |
| `FileAssociationRegistrar` | `shell/FileAssociationRegistrar.kt` | 用 `reg.exe` 写/删 HKCU 六条键、注册前 `reg export` 备份、`--status` 快照；`LauncherPaths` 推导 exe | `ProcessBuilder`；`FileAssociationRegistrarTest` 校验命令与计划 |
| `DropFiles` | `shell/DropFiles.kt` | 拖入路径过滤与「被拒数量」统计 | 纯函数，`DropFilesTest` |
| `DraftRequests` / `Notices` | `commonMain/navigation/ShellBridge.kt` | 外壳 → 界面的一次性投递（`replay = 1`，界面处理完 `consume()`） | 移动端不投递等于不存在 |
| `DesktopShellContainer` | `data/DesktopAppContainer.kt` | 把 `AppContainer` 包成可 `close()` 的容器，供 `quitApp()` 关库 | `createDesktopShellContainer()` |

`main.kt` 现在只做装配：`main(args)` → `DesktopArgs.parse` → `startupDrafts` → `acquireSingleInstance` → `createDesktopShellContainer()` →
`application { DesktopShell(...) ; Window(decoration = WindowDecoration.Undecorated(), ...) { Column { PlumeTitleBar(...) ; Box(weight 1f) { App(...) ; CloseRequestDialog(...) } } } }` + shutdown hook。
顶栏的菜单定义在 `buildChromeMenus(bus, openNewWindow, shell)`，下拉面板由 `PlumeTitleBar.kt` 绘制。

### 4.2 启动流程

```mermaid
flowchart TD
    A["Plume.exe（jpackage 启动器）"] --> B["DesktopArgs.parse：--version / CLI / 裸路径 / --open"]
    B -- "--version" --> V["打印（或 --report 落盘）后退出"]
    B -- "--associate 等 CLI" --> C{"SingleInstance.acquire"}
    C -- "Held：已有实例" --> F["20s 超时内转发 ASSOCIATE/UNASSOCIATE，打印结果"]
    C -- "Primary" --> L["本地执行 reg.exe，写 --report 文件，退出"]
    B -- "普通启动" --> S["startupDrafts(路径) → 第一份作为 startScreen 草稿，其余进 DraftRequests"]
    S --> C
    C -- "Held" --> T["转发 FOCUS/OPEN → 成功即 exitProcess(0)"]
    C -- "Blocked" --> U["提示：正在启动 / 无响应（PID+数据目录）/ 版本不符 / 会话不同 / 锁错误 → 重试或退出"]
    C -- "Primary" --> G["绑定 127.0.0.1:0，写 instance.json（v/port/token/pid/startedAt/session/appVersion）"]
    G --> H["createDesktopShellContainer()：打开 plume.db"]
    H --> I["DesktopShell.installTray()：成功则托盘可用，失败降级"]
    I --> J["Window（Undecorated）：restoreGeometry → PlumeTitleBar + Compose App"]
    J --> K["attachWindow：监听移动/缩放记 lastNormalBounds；挂 DropTarget；处理积压请求"]
    J --> M["shutdown hook → cleanupForShutdown()（幂等兜底）"]
```

**启动期竞态**：`AppCommands` 是 `SharedFlow` + `tryEmit`，窗口还没组成时投递会丢。所以启动参数里的 `.md` **不进命令流**：
第一份直接作为 `App()` 的起始屏幕草稿，其余进 `DraftRequests`（`replay = 1`，界面收集到首帧后再处理）。

### 4.3 单实例：锁 + 控制端口协议

**互斥**靠数据目录里的 `instance.lock`（`FileChannel.tryLock()`）：操作系统在进程死亡时自动释放，这正是「上一个实例崩溃后残留锁」的自愈手段。

**握手判定顺序**（`SingleInstance.acquireOrForward`）：

```mermaid
flowchart TD
    A["DataDir 存在 → 打开 instance.lock，tryLock()"] -->|"成功：Primary"| P["成为首实例"]
    A -->|"null / OverlappingFileLockException"| B["读 instance.json"]
    B -->|"读不到"| B1["每 100ms 轮询，最多 2s"]
    B1 -->|"仍读不到"| B2["Blocked STARTING"]
    B1 -->|"读到"| C
    B -->|"读到"| C{"v == 1 且 appVersion 相符 且 session 相符？"}
    C -->|"否"| C1["Blocked VERSION_MISMATCH / SESSION_MISMATCH"]
    C -->|"是"| D["连 127.0.0.1:port，写一行 JSON，读一行"]
    D -->|"成功"| E["Forwarded(response)"]
    D -->|"连接失败"| F{"instance.json 的 age"}
    F -->|"≤ 10s"| F1["Blocked STARTING（首实例还在启动）"]
    F -->|"超过 10s"| F2["Blocked UNRESPONSIVE"]
    A -->|"其他 IO 错误"| X["Blocked LOCK_ERROR"]
```

| 情况 | 判据 | 行为 |
| --- | --- | --- |
| 首实例正常 | 锁被持有 + `instance.json` 可读 + 端口可连 | 转发 → 本进程 `exitProcess(0)`（用户无感） |
| 首实例正在启动 | 锁被持有 + 端口未开 / 文件缺失 | 轮询最多 2s；仍失败提示「另一个羽记正在启动，请稍候」并可重试 |
| 首实例已崩溃 | `tryLock()` 成功（OS 已释放） | 本实例成为主实例，覆盖 `instance.json` |
| 首实例卡死 | 锁被持有 + `instance.json` 年龄 > 10s + 连接超时 | 对话框：**重试** / **如何结束它…**（给出 PID 与数据目录）/ **取消**；不夺锁、不杀进程 |

**协议**（`shell/ControlProtocol.kt`，`VERSION = 1`，单行、≤ 8 KiB、`SO_TIMEOUT` 800ms）：

| 报文 | 字段 |
| --- | --- |
| 请求 | `{"v":1,"token":"<一次性 token>","op":"focus\|open\|associate\|unassociate","paths":["C:\\a.md"]}`（`open` 必带 1–8 条路径；`associate` / `unassociate` 的 `paths` 只用来携带 `--dry-run`；`focus` 为空） |
| 响应 | `{"v":1,"ok":true,"opened":1,"reason":"..."}`（`reason` 用于「首实例还没就绪」等诊断） |
| 首实例信息 | `{"v","port","token","pid","startedAt","session","appVersion"}`，写 `instance.json`（临时文件 + `ATOMIC_MOVE`） |

字段不要混：`instance.json` 只存**首实例信息**（端口、token、PID、会话等），**没有** `op` / `paths`；
`op` 与 `paths` 只出现在第二实例→首实例的**请求** JSON 里（`focus` 无路径，`open` 1–8 条，`associate` / `unassociate` 只允许携带 `--dry-run`）。

- token：每次启动 `SecureRandom` 32 字节 → base64url，无 padding；**威胁模型**：只防「端口被别的程序占用 / 扫描」，防不住同一用户下的恶意进程（那种进程本来就能直接读数据库）。
- 编码是**手写扁平 JSON**：协议只有三种固定形状，需要精确控制坏输入（嵌套、对象数组、`null`、浮点、超长）的拒绝行为，且不引入桌面侧序列化依赖。
- 首实例 `accept` 在守护线程 `plume-single-instance` 里跑，每连接 `SO_TIMEOUT=800ms`；token 不符 / 解码失败回 `ok=false` 与 `bad-*` 原因，由第二实例打印。

### 4.4 打开 `.md` 与文件关联的数据流

```mermaid
sequenceDiagram
    autonumber
    participant U as 用户
    participant EXP as 资源管理器
    participant P2 as 第二实例
    participant P1 as 首实例（已运行）
    participant IMP as MarkdownImport / DraftImporter
    participant UI as NoteEditorScreen
    U->>EXP: 双击 C:\notes\a.md
    EXP->>P2: "Plume.exe" "C:\notes\a.md"
    P2->>P1: OPEN + paths（一行 JSON，token 校验）
    P1->>P1: showWindow()（从托盘恢复）并等窗口真正可见（≤550ms）
    P1-->>P2: {"ok":true,"opened":1} 或 {"ok":false,"reason":"not-ready"}
    P2-->>U: 进程退出
    P1->>IMP: 读文件（≤8MB，UTF-16 BOM → UTF-8 → native.encoding / GB18030）
    IMP-->>P1: NoteDraft(title, body, sourcePath)（按 canonicalPath 去重）
    P1->>UI: DraftRequests.deliver → 进编辑器（未保存）
    Note over UI: 状态栏「尚未保存 · 来自 a.md」；原文件始终不被写回
```

**两种关联形态与工具链**：

| 形态 | 触发方式 | 注册来源 |
| --- | --- | --- |
| **安装版（MSI）** | 安装器声明 `fileAssociation("md", "text/markdown", "羽记 Markdown")`，由安装器登记 ProgID 与打开命令（安装器实际写入的键未核对，见 §10.1） | `composeApp/build.gradle.kts` 的 `nativeDistributions.windows { }`（Compose 1.12 是**方法** `fileAssociation(...)`，没有 `fileAssociations { }` 块；`app-image` 形态不支持该选项） |
| **便携版** | 双击 `scripts/associate-windows.cmd`（或应用内 `Plume.exe --associate`） | 应用内 `FileAssociationRegistrar.kt` 用 `reg.exe` 写六条键（下表） |
| **卸载 / 回滚** | `scripts/unassociate-windows.cmd`、`Plume.exe --unassociate` | 对称删除；`.md` 默认值**只在仍指向 `Plume.md` 时**还原 |

两种形态约定共用同一个 ProgID（`Plume.md`）：应用内注册写 §5.4 的六条键；安装器的写入位置待 MSI 构建后核对（§10.1 第 4 条）。
设计上即使两处键名有差异也不会互相破坏——都指向同一 ProgID 与同一启动命令，且都只动 `HKCU\Software\Classes`。
`org.jetbrains.compose` 1.12.2 插件签名已用 `javap` 核实（见 §9.3）。

**CLI 结果回传与超时**：`Plume.exe` 是 GUI 子系统（没有控制台），`--status` / `--associate` / `--unassociate` 把结果写到
`--report <文件>`（UTF-8；未给时只 `println`）。`associate-windows.cmd` / `unassociate-windows.cmd` 以
`start "" /b "%APP%" <op> --report "%REPORT%"` 发起，随后最多 90 次 × 约 1 s（`ping -n 2 127.0.0.1`）轮询报告文件，读到即 `type` 并删除：
**（脚本自身的退出码）超时 90 s 退出码 3，用户取消 1，用法错误 / 找不到 `Plume.exe` 2，成功 0**；`Plume.exe` 自身只有 0 / 2 两个退出码（§4.6）。已有首实例时，CLI 不本地写注册表，而是把 `ASSOCIATE` / `UNASSOCIATE`
转发给首实例（客户端超时 20 s，`SingleInstance.sendOnce(..., 20_000)`），首实例执行完把结果回给 CLI。

### 4.5 关闭状态机（实现）

```mermaid
stateDiagram-v2
    [*] --> Visible
    Visible --> Ask: 点 X（behavior=ask，托盘可用）
    Ask --> Hidden: 选「最小化到托盘」
    Ask --> Exit: 选「退出」
    Ask --> Visible: 「取消」/ Esc / 点遮罩
    Visible --> Hidden: 点 X（behavior=minimize）
    Visible --> Exit: 点 X（behavior=quit 或托盘不可用）
    Hidden --> Visible: 托盘单击 / 双击、「显示主窗口」、「新建笔记」、第二实例请求
    Hidden --> Exit: 托盘「退出」/ 菜单「退出」/ Ctrl+Q / 系统注销
    Visible --> Exit: 菜单「退出」/ Ctrl+Q
    Exit --> [*]
```

`quitApp()` 是**唯一**退出通道，顺序固定：标记 `quitting` → 保存几何 → 移除托盘图标 → 关数据库（`container.close()`）→ 释放 `instance.lock` 并删 `instance.json` → `exitApplication()` → 兜底 `exitProcess(0)`。
shutdown hook（注销 / 关机 / 任务管理器结束）调用同一套 `cleanupForShutdown()`，幂等、不重复关库。

**为什么隐藏要用 `isVisible = false` 而不是 `dispose()` 或 `isMinimized`**：`dispose()` 之后 Compose 的 `WindowState` 就废了；`isMinimized` 会在任务栏留一个最小化按钮，
不符合「关闭到托盘」的观感。R1 spike 已确认：唯一窗口 `isVisible=false` 后进程仍存活（心跳持续 65s）、可从 EDT 恢复显示。

### 4.6 转发失败的非阻塞语义（实现）

第二实例把意图转发出去之后，**无论成功失败都立刻结束进程**，失败信息只走 stderr：

| 环节 | 行为 |
| --- | --- |
| `SingleInstance.acquireOrForward` | 拿到锁 → `AcquireResult.Primary`；连上首实例 → `AcquireResult.Forwarded(response)`；没就绪 / 可能卡死 → `AcquireResult.Blocked` |
| `handleForwardedResponse` | `ok=true` → 退出码 0、静默；`ok=false` → 把首实例的 `reason`（多行摘要）折成一行写 stderr，返回 `EXIT_FORWARD_FAILED = 2`（`main.kt`） |
| `main` | 非 `Primary` 分支调用 `exitProcess(acquired.exitCode)`；AWT / 启动器线程不是守护线程，必须显式退出（`StartupAcquire.Cancelled` 也是 0） |
| 用户可见提示 | 由**首实例**的 `Notices` 横幅显示（单一通道）；第二实例**绝不弹模态框**，避免同一条错误出现两遍、也避免对话框把第二实例挂住 |

**为什么失败不弹窗**：双击一个坏文件时弹两个窗口（首实例横幅 + 第二实例错误框）比只弹一个更糟；脚本里 `--open` 也会阻塞在无人点击的对话框上。
`--help` 给出的退出码约定因此只有两条：**0 = 成功（含转发给已运行实例并已完成）**、**2 = 转发失败或请求被拒绝**；其余细节（`--open` / `--associate` / `--report` 等）见 `--help`。

**与 `Blocked` 的区别**：`Forwarded` 的失败是首实例**明确答复 `ok=false`**（文件不存在、编码失败、关联被拒），不弹窗；
`Blocked`（`STARTING` / `UNRESPONSIVE` / `VERSION_MISMATCH` / `SESSION_MISMATCH`）是**首实例没准备好或可能卡死**，第二实例会先弹「重试 / 如何结束它… / 取消」对话框（D13），由用户决定。

**实测（t10，2026-12-03）**：首实例已运行时执行 `Plume.exe --open "不存在的.md"` → **214 ms 返回、退出码 2**、stderr 61 字节（GBK 提示）、无残留进程；
首实例只出现一条横幅，第二实例无窗口、无对话框。

---

## 5. 设计决策

格式统一为：**选 X，否 Y —— 因为 Z**，并附实现落点与已知限制。**D5（已知限制）与 D24（Win10 走查清单）不是取舍**，而是必须落实的事实与检查项。

### 5.1 托盘

**D1 图标来源：选「运行时从 `desktopMain/resources/icon.png` 缩放」，否「从 `plume.ico` 提取 16/32 位图」。**
因为 JDK 的 `ImageIO` **不支持 ICO 解码**，而 `plume.ico` 只有一条 256×256 的 PNG 条目（`scripts/make-ico.js`），想拿小尺寸只能自己写 ICO 目录解析或引第三方解码库，为一个托盘图标不值得。
*实现*：`platform/DesktopTray.kt` 从 classpath 读 `/icon.png`（`ImageIO.read`），缩放到 `SystemTray.trayIconSize`（不低于 16px）的双三次结果，`setImageAutoSize(true)` 兜底；没有 ICO 依赖。

**D2 点击语义：选「左键单击 = 显示并聚焦主窗口，双击 = 同样行为（幂等）」，否「左键弹菜单」。**
因为 Windows 通知区域应用的通行语义是单击打开主界面；AWT 的 `PopupMenu` 本来就只由右键触发，左键单击由 `MouseListener` 接（`BUTTON1` 的 `mouseClicked` 单击与双击都会到）。
*代价*：双击时 `mouseClicked` 会先来一次 `clickCount=1`，显示两次 —— 幂等，无副作用。

**D3 托盘菜单：选「显示主窗口 / 新建笔记 / 打开百科 / 打开数据目录 / 退出」，否「另建一套托盘专属命令」。**
因为窗口菜单、快捷键、托盘三处必须给同一个行为：托盘项一律翻译成 `AppCommand` 或 `DesktopShell` 方法。退出在最后且单独分隔，减少误点。

**D4 无托盘环境：选「降级为关闭即退出，并忽略『最小化到托盘』偏好」，否「无托盘也硬隐藏窗口」。**
因为 `SystemTray.isSupported()` 在 Windows 上通常为 true，但 Explorer 崩溃、企业策略、远程会话等场景可能为 false；此时把窗口藏起来等于应用凭空消失。
*实现*：`ClosePolicy.decide` 第一分支就是「托盘不可用 → Quit」，注册 `AWTException` / `SecurityException` 与「不支持」走同一条降级路径。

**D5 已知限制：Explorer 重启 / 溢出区。** 注册失败只记为「无托盘」、不阻塞启动；Explorer 重启后通知区域图标可能丢失，用户仍可用开始菜单重新打开（第二实例会转发到首实例）。
Win10 / Win11 默认把新图标放进「^ 溢出区」，因此「关闭到托盘后首次」的托盘气泡会说明「以后可在任务栏右下角 ^ 里找到羽记」。

### 5.2 关闭语义

**D6 三态：选 `ask / minimize / quit` 持久化三态 + 首次询问带「记住我的选择」复选框，否「每次问」或「默认最小化」。**
因为常驻党希望永远不被打断，用完即走党希望关了就退；每次问是骚扰，默认最小化则让「想退出」的人找不到出口。`ask` 是默认值，只有勾选才落定（`DesktopPrefs` 的 `close.behavior`）。

**D7 询问对话框：选「Compose Material3 `AlertDialog`（窗口内浮层）」，否「AWT `Dialog`（独立原生窗）」。**
因为关闭动作发生在 `onCloseRequest`，弹 AWT 模态窗要和「窗口正在关闭」的时序打架；窗口内浮层只需在 `onCloseRequest` 里**拒绝关闭**并置 `showCloseDialog=true`，主题一致、不跨线程。
*实现*：`CloseRequestDialog` 只有勾选「记住我的选择」时才写偏好；连续点 X 不会叠出多个对话框（`showCloseDialog` 是单个布尔状态）。

**D8 托盘「退出」必须真退出：选「唯一退出通道 `quitApp()`：存几何 → 移除 `TrayIcon` → 关 `SqlDriver` → `exitApplication()`」，否「只把窗口藏起来」。**
因为托盘残留进程会持久占着 `instance.lock`：用户以为关了，再双击 `.md` 却被单实例拦截，表现成「打不开」；不 `remove` 托盘图标还会留「幽灵图标」。
*实现*：菜单「退出」、托盘「退出」、`Ctrl+Q` 调同一个函数；`quitting` 用 `AtomicBoolean.compareAndSet` 保证只执行一次。

**D9 后台保持数据库连接：选「托盘常驻时连接不断开」，否「隐藏即关库、显示再重连」。**
因为 SQLite 单连接空闲成本≈0，而重连要重跑 `SchemaUpgrade.ensure()`，还把「双击 `.md` 立刻可写」变成有条件可用。托盘常驻的本质就是「随时可被唤起」，别让唤起路径上有阻塞 IO。
*代价*：进程被强杀时 WAL 需恢复 —— SQLite 本来就能自恢复；退出路径已显式 `close()`。

**生命周期细节（实现已照此收敛）**：

1. AWT 的关闭事件先到 `onCloseRequest`，回调里**什么都不销毁**就等于「拒绝关闭」，窗口原样保留 —— 询问对话框挂在这个状态上。
2. 「最小化到托盘」用 `window.isVisible = false`（不是 `dispose()`，也不 `isMinimized`）；恢复用 `isVisible = true` + `toFront()` + `requestFocus()`，并在 `showWindow()` 里取消 `ICONIFIED`。
3. 恢复显示必须在 EDT 上执行；外壳用 `runOnUi` 再做一次「EDT 直执行 / 否则 `invokeLater`」分流，避免重复投递导致「隐藏被绘制任务抵消」。
4. `Runtime.addShutdownHook` 也会在注销 / 关机时触发，只做幂等的兜底，不能当成唯一的保存点。

**D10 保存后停留：选「保存成功留在编辑器并提示『已保存』（仅桌面）」，否「沿用保存即返回列表」。**
因为 PC 用户按 `Ctrl+S` 的肌肉记忆是「存盘继续写」。**评审决议 2** 明确了范围：只改桌面，移动端 / 鸿蒙保持「保存后返回列表」。
*实现*：`NoteEditorScreen` 增加可选参数 `draftTitle / draftBody / draftSource`，页内 `workingId by remember(noteId)` 承接首次保存后的 id（二次保存 / 删除都用它，防重复插入）；
保存后用 `isDesktopPlatform` 判断是否 `onDone()`。

### 5.3 单实例

**D11 选型：选「数据目录文件锁（`FileChannel.tryLock`）+ 回环 TCP 控制端口」，否「纯锁文件轮询」，否「命名管道」，否「固定端口」。**
- **互斥**只能靠文件锁：`FileLock` 由操作系统在进程死亡时自动释放，解决「上一个实例崩溃后残留锁」这个最难的自愈问题。
- **纯锁文件轮询**：第二实例写 `requests/<ts>.json`、首实例 `WatchService` 轮询 —— 能 work，但延迟取决于轮询间隔，首实例在模态对话框里时依然要等。
- **命名管道**：Windows 原生命名管道 `\\.\pipe\<name>` 在 JDK 没有公开 API，要稳定使用只能 JNI/JNA，违反「只用公开 API」。
- **固定端口**：会与其他软件撞端口，也容易被本机其他进程冒充。

*实现*：锁文件 `%APPDATA%\ASD\Plume\instance.lock`；首实例 `ServerSocket(0, 8, InetAddress.getLoopbackAddress())` 取临时端口；`instance.json` 用「临时文件 + `ATOMIC_MOVE`」原子落盘；所有组件都把 `dataDir` 作构造参数（测试用临时目录，不依赖环境变量）。

**D12 协议：选「单行 JSON + 一次性随机 token + 版本号」，否「裸文本命令」。**
因为要防两类误连：端口被别的程序监听（token 校验），以及新旧版本同时存在（`v` 不匹配时提示升级而不是乱解析）。字段与校验见 §4.3。
*威胁模型*：token 只能防「误连」和「端口扫描」，防不住同一用户下的恶意进程 —— 不假装它是安全边界。

**D13 自愈：选「不夺锁、不杀进程、原地重试」，否「检测到卡死就强杀首实例」。**
因为强杀会丢用户未保存的编辑，而且「卡死」的判据不可靠（首实例可能只是卡在一个模态文件对话框上）。四种情况的判据见 §4.3 表；
`instance.json` 里的 pid 只用于**诊断与提示**（PID 会复用），真正确认存活的是「锁可不可拿 + 端口通不通」。

**D14 多会话：选「`instance.json` 记录 `SESSIONNAME`，跨会话不转发而是提示」，否「跨会话照常转发」。**
因为同一用户在 RDP 与控制台各开一个会话时，Roaming 数据目录共享，而「转发到另一个会话的窗口」既做不到又危险（两个进程写同一个 SQLite）。

### 5.4 文件关联

**D15 实现位置：选「应用内用 `reg.exe` 写 HKCU（安装版与便携版共用的运行时能力）」，安装版另有 jpackage 声明，否「只依赖 jpackage」。**

**事实（Compose Multiplatform 1.12.2，`javap` 核实插件签名 + 真机注册验证）**：Gradle DSL 是**方法调用**，
没有 `fileAssociations { }` 块（`fileAssociations` 只是插件任务上的属性名，不是 DSL 块）：

```kotlin
// composeApp/build.gradle.kts · nativeDistributions.windows { }
fileAssociation(
    extension = "md",
    mimeType = "text/markdown",
    description = "羽记 Markdown",
)
```

> 写作更正：设计初稿曾断言「Compose 1.12 DSL 没有文件关联选项」，评审时一度改成 `fileAssociations { ... }` 块——**两种写法都不对**，
> 以上面的方法调用为准。jpackage 的 **MSI** 形态接受该选项；**app-image（便携版）** 不接受，所以便携版只能运行时写。

- **安装版**：构建期声明关联，jpackage → MSI 安装时由安装器登记同一 ProgID（`Plume.md`）与打开命令。
  **注意**：本机未构建 MSI（无 WiX），安装器实际写入的键位置尚未核对（见 §10.1 第 4 条），所以「与应用内六键完全同键名」目前只是设计意图，不是已验证事实。
- **便携版**：没有安装器，只能应用内写 HKCU：`Plume.exe --associate`，或双击 `scripts/associate-windows.cmd`。
- **为什么仍要应用内一份**：便携版要能自注册；`--unassociate` 提供对称回滚；`--status` 能告诉用户「现在双击会打开谁」；`.cmd` 只是转发器，注册命令只有一处实现。

**D16 注册表边界：选「只写 `HKCU\Software\Classes` 下的 ProgID、`OpenWithProgids` 与 `Applications`」，否「写 `FileExts\.md\UserChoice` 强行当默认」。**
因为 Windows 8 起 `UserChoice` 带用户 SID 参与的哈希保护，任何程序都不能合法写入；硬写会得到「此应用无法默认打开」甚至资源管理器行为异常。
`FileAssociationRegistrar.kt` 里 `UserChoice` 只以**只读**方式出现在 `--status` 里。

| # | 键（均在 HKCU 下） | 名称 | 类型 | 值 | 作用 |
| --- | --- | --- | --- | --- | --- |
| 1 | `Software\Classes\Plume.md` | (默认) | REG_SZ | `Markdown 文档` | ProgID 描述 |
| 2 | `Software\Classes\Plume.md\DefaultIcon` | (默认) | REG_SZ | `"<exe>",0` | 资源管理器里的文档图标 |
| 3 | `Software\Classes\Plume.md\shell\open\command` | (默认) | REG_SZ | `"<exe>" "%1"` | 双击命令（裸路径，`DesktopArgs` 接受裸路径与 `--open` 两种写法） |
| 4 | `Software\Classes\.md\OpenWithProgids` | `Plume.md` | REG_NONE | （空） | 进入「打开方式」列表 |
| 5 | `Software\Classes\.md` | (默认) | REG_SZ | `Plume.md`（**仅当原值为空或已是 `Plume.md`** 时写） | 无 `UserChoice` 时直接生效 |
| 6 | `Software\Classes\Applications\Plume.exe\shell\open\command` | (默认) | REG_SZ | 同 #3 | 「打开方式 → 更多应用」里可手动选中 |

- **备份**：真正执行前先 `reg export` 两个子树到数据目录 `%APPDATA%\ASD\Plume\assoc-backup\`：`dot-md-<时间戳>.reg`（`HKCU\Software\Classes\.md`）与 `Plume.md-<时间戳>.reg`（ProgID）；
  `--dry-run` 只打印计划，不写不备份。
- **回滚对称性**：注册前把 `.md` 原默认值记进 prefs `assoc.prevDefault`；反关联时删 #1–#3 的 ProgID 整键、删 #4 里自己那个值、
  **仅当** `.md` 默认仍是 `Plume.md` 时才还原 `assoc.prevDefault`（空则删默认值）、**仅当** #6 的 command 仍指向本 exe 时才删 `Applications\Plume.exe`。
- **刷新**：注册后尽力执行 `ie4uinit.exe -show`（3s 超时，静默失败）；界面提示里写明「若图标未刷新，重新登录或重启资源管理器即可」。
- **拒绝场景**：当前进程不是 `Plume.exe` 启动器（如 `gradle run` 的 `java.exe`）时**拒绝**写入 —— `LauncherPaths` 会拒绝把 `java.exe` 写进关联。

**D17 两种形态：选「安装版由安装器声明 + 便携版附带 `associate-windows.cmd` / `unassociate-windows.cmd`（都转发到应用内 CLI）」，否「安装即静默关联」「首启弹窗自动询问」。**
因为静默改注册表是流氓软件行为。实现阶段**没有做**「首启动询问 + 设置页开关」（见 §10 未实现），当前入口只有：
`--associate` / `--unassociate` / `--status` 命令行、两个 `.cmd` 脚本、以及安装器声明。
*提示文案*（注册成功）：『已登记为 Markdown 文件的打开方式；Windows 不允许程序自动抢占默认程序，如需默认请右键 `.md` →「打开方式」→「选择其他应用」→ 勾选「始终使用」。』

**D18 参数解析：选「`--open <path>` 与裸路径都接受，另加 CLI 子命令」，否「只认 `--open`」或「只认 argv[0]」。**
因为关联命令写的是 `"%1"`（裸路径），脚本更愿意写 `--open "C:\a.md"`；两者都支持才不会出现「命令行能开、双击打不开」的错觉。
相对路径按 `user.dir` 解析；最多 8 个路径，超出部分记为「已忽略」；不存在的路径导入时报「找不到文件」并跳过。

| 参数 | 含义 |
| --- | --- |
| `--open <路径>` / `--open=<路径>` / 裸路径 | 作为草稿打开（可重复，≤8） |
| `--associate` / `--unassociate` | 登记 / 取消 `.md` 打开方式（CLI，不显示窗口；有实例时转发给首实例执行） |
| `--status` | 打印六条键与 `UserChoice` 的当前状态 |
| `--dry-run` | 与 `--associate` / `--unassociate` 连用，只打印计划 |
| `--report <文件>` | 把 CLI 输出写到 UTF-8 文件（GUI 子系统的 `Plume.exe` 没有可用的 stdout，`.cmd` 靠它取结果） |
| `--version` / `-v` | 打印版本 |

**D19 `.md` 的语义：选「读入为『未保存草稿』，标题 = 文件名去扩展名，正文 = 文件内容，保存后才成为笔记」，否「把文件当作文档本体、编辑即回写」。**
因为现有模型是「笔记存 SQLite、图片存 `images/`」，没有「文件即文档」的概念；双向绑定要引入文件监视、外部修改冲突、原子写，是另一个特性。原文件永远不动。
*边界衔接*：`.md` 只进**笔记编辑器**，不进百科阅读器；状态栏标注「来自 <文件名>」。
*去重*：`DraftImporter` 在进程内维护「canonicalPath → 已导入草稿」，同一文件重复双击不会开第二份；进程重启后映射消失（可接受：保存后已是普通笔记）。

**D20 编码：选「UTF-16 BOM → UTF-8（去 BOM）→ 本地 ANSI 代码页（`native.encoding`）→ `GB18030` 兜底 → 仍失败给明确提示」，否「一律按 UTF-8 硬读」。**
因为中文 Windows 上旧工具导出的 `.md` 常是 GBK。注意 **JDK 18 起 `Charset.defaultCharset()` 恒为 UTF-8（JEP 400）**，拿不到系统 ANSI 代码页；
真正代表「中文 Windows 本地编码」的是系统属性 `native.encoding`（CP936/GBK）。因此回退链是 `native.encoding` → `defaultCharset`（非 UTF-8 时）→ `GB18030`；
三者都取不到（jlink 裁掉 `jdk.charsets`）或仍解码失败时，编辑器给出明确提示而不是静默无反应。
*上限*：单文件 > 8 MB 拒绝导入并提示「羽记最多导入 8 MB」。
*扩展名差异*：拖拽层（`DropFiles`）接受 `.md` / `.markdown` / `.mdown` / `.mkd` 四种，**导入层（`MarkdownImport.isMarkdown`）只接受 `.md`** —— 拖入 `.markdown` 会被过滤成「已忽略」。

> 验收结论（t9，2026-12-03）：`composeApp/build.gradle.kts` 的 `modules(...)` 现含 `jdk.charsets` / `jdk.localedata` / `java.management`。
> 重新打包后 GBK 编码 `.md` 的正文正确显示；读取失败时编辑器出现一条横幅且**不新增草稿**（不再出现「双击没反应」）。

### 5.5 Win10 兼容与 DPI

**D21 API 白名单：选「JVM 17 字节码可编译 + JDK 21 运行时可用」的交集，否「看到 JDK 21 新 API 就用」。**
因为 `jvmTarget` 是 17（`composeApp/build.gradle.kts` 的 `jvmTarget.set(JvmTarget.JVM_17)`）。本期用到的都是老 API：`FileChannel`/`FileLock`、`ServerSocket`、`ProcessHandle`（9）、`SystemTray`（6）、`java.util.prefs`、`ProcessBuilder`、`Files.move`。
**明确避免**：Mica / Acrylic、任务栏 badge、Toast 通知、`DwmSetWindowAttribute`。

**D22 窗口几何：选「AWT 像素 bounds（`window.bounds`）+ 屏幕工作区校验 + 最大化标志」，否「Compose `WindowState` 的 Dp 位置/尺寸」。**
因为混合 DPI 下 Dp↔px 是按**窗口当前所在屏**的密度换算的，跨屏恢复会漂移；AWT bounds 是系统真值。
*实现*：`DesktopShell.attachWindow` 先 `restoreGeometry()`（`WindowGeometry.restore`：与所有屏工作区交集 <25% → 回落主屏居中；宽高 clamp 到工作区 90%）；
组件移动 / 缩放时记 `lastNormalBounds`（忽略不可见 / 最大化 / 最小化）；`saveGeometry()` 最大化时存 `lastNormalBounds`，否则存当前 bounds。
启动时的「首帧前」Dp 尺寸由 `main.kt` 的 `startupWindow()` 根据保存的像素 bounds ÷ 主屏 scale 换算后交给 `rememberWindowState`。

> 验收结论（t9，2026-12-03）：修复后越界存储值（`9000, 9000`）启动即落在主屏工作区内 —— 100% 缩放 → `1040,334,480×820`；
> 125% 缩放 → `784,185,594×875`（尺寸按 DPI 换算）；正常值 `(200,200)` 逐像素一致；最大化恢复后 `showCmd=3`（最大化）。

**D23 最小尺寸与菜单字号：选「最小尺寸按当前屏 scale 换算成像素并随 DPI 变化重设」，否「写死 380×560 px」。**
因为 150% 下 380 px 只有 253 dp，窗口内容会挤爆。*实现*：`WindowGeometry.minSizeFor(scale)` = `380×560 × max(scale, 0.5)`，
启动时按 `graphicsConfiguration.defaultTransform.scaleX` 设置 `window.minimumSize`，并监听 `componentMoved/Resized` 在跨屏时重算（100% → 380×560，125% → 475×700，150% → 570×840 像素）。
顶栏与下拉菜单字号固定 12.5sp、行高 32dp、顶栏 40dp，随 Compose 密度自动缩放。

**D24 Win10 22H2 走查清单**

| 项 | 预期 | 当前状态 |
| --- | --- | --- |
| JDK 21 运行 | OK | 本机 Win11 已验证；**Win10 真机本机不可得** |
| `SystemTray.isSupported()` | true | 已验证（Win11）；false 分支由 `ClosePolicy` 单测覆盖 |
| 托盘图标尺寸 | 100%=16、125%=20、150%=24 px | 取 `trayIconSize`，125% 有截图 |
| 托盘图标溢出区 | 默认折叠进 `^` | Win11 已观察到 |
| Compose 渲染 | D3D11，必要时软件回退 | 本机默认路径可用 |
| `isSystemInDarkTheme()` | 读 `AppsUseLightTheme` | 既有行为不变 |
| jpackage MSI | per-user 安装到 `%LOCALAPPDATA%`，免 UAC；卸载**不删** `%APPDATA%\ASD\Plume` | 本机无 WiX，未构建 |
| 标题栏 | 自绘 `PlumeTitleBar`（`ChromePalette` 跟随主题：浅色 `#EFEAE1`、深色 `#171614`）；不做 Mica / Acrylic | D34 |

**DPI 实测覆盖度**：本机显示为 100% 与 125%，**150% 未实测**；缩放（125%）下窗口与最小尺寸的表现见截图 `docs/screenshots/windows-shell-dpi-125.png`。

### 5.6 PC 交互范式

**D25 菜单与快捷键一一对应：选「每个菜单项都显示快捷键，快捷键都进 `AppCommand` 或 `DesktopShell`」，否「菜单可见但快捷键藏在代码里」。**
现有表见 §3.3。本期**实际新增**的只有 `Ctrl+Q`（退出）与 `Ctrl+Shift+D`（打开数据目录）；设计里还计划了 `Ctrl+O`（打开文件）与 `F1`（关于），未实现（§10）。

**D26 右键上下文菜单：选「Compose `DropdownMenu` + `pointerInput` 识别次要键」，否「AWT `ContextMenuArea`」。**
因为 `ContextMenuArea` 的菜单外观不读 Material3 的 `colorScheme`，深色主题下会割裂；自绘 `DropdownMenu` 主题一致。
*实现*：`NotesListScreen` 的卡片挂 `Modifier.onSecondaryClick`（`PointerEventType.Press` + `buttons.isSecondaryPressed`），菜单三项：打开 / 复制标题 / 删除…；删除与垃圾桶图标共用同一个二次确认对话框。
*未实现*：设计里提到的「编辑器右键菜单（复制 / 粘贴 / 全选 / 插入图片）」未做 —— Compose 1.12 没有公开的 undo 控制器，整个菜单收益有限。

**D27 拖拽：选「AWT `DropTarget` + `DataFlavor.javaFileListFlavor`」，否「Compose 的实验性拖拽 API」。**
因为 AWT `DropTarget` 是 JDK 公开 API，能直接拿到真实文件路径。*实现*：`main.kt` 在 `LaunchedEffect` 里给 `window.dropTarget = DropTarget(...)`，
`DesktopShell.receiveDroppedPaths` 用 `DropFiles.markdownOnly` 过滤，与第二实例 `OPEN` 共用 `pendingOpenPaths` → `DraftImporter` → `DraftRequests`。
拖入非 Markdown 时托盘气泡提示「只支持拖入 Markdown 文件（.md）」，不弹窗。

**D28 状态栏：选「所有平台统一加一条单行状态栏」，否「只在桌面端显示」。**
因为多一个 `expect/actual` 就多一处构建风险。*实现*：`NoteEditorScreen` 底部 `EditorFooter(charCount, updatedLabel, sourceLabel)`：字数（按 Unicode code point，代理对算 1）· 保存状态 ·「来自 <文件名>」（长路径中间省略）。

面板宽度可拖拽：三栏之间是 1dp 发丝线 + 两侧各 5dp 命中区（共 10dp），悬停 / 拖动浮出 3×56dp 圆角竖条，拖完立即记住（`pane.sidebar/list/inspector`，见 D31 与 §6.1）；`Ctrl+I` 开关右侧信息栏。

**D29 空状态：选「在现有空状态副文案里补一句引导」，否「新建一套桌面专属引导页」。** 复用 `EmptyState`，成本最低，移动端看到也无害。

**D30 设置分组：设计为「向 `AppContainer` 注入可空的 `DesktopShellSettings`，非空才渲染『桌面』分组」。**
理由（不让 `AppSettings` 塞桌面字段）成立，但**本期未实现**：设置页没有「桌面」分组，关闭行为目前只能通过删除 prefs 键 `close.behavior` 回到 `ask`。列入 §10。

**D31 面板宽度可拖拽且记忆：选「三个手柄 + `java.util.prefs` 存 dp」，否「固定宽度」或「存像素」。**
理由：桌面用户会在 27" 与 13" 之间切换，固定 228/344/272 总有一边不顺手；存 dp 才能在不同 DPI 下保持视觉比例。区间 `sidebar 180–320`、`list 280–560`、`inspector 220–420`，`clamped()` 兜住越界与 `NaN`。
*实现*：`DesktopPaneWidths.kt`（expect + 四个 actual：桌面读写 prefs，Android/iOS/鸿蒙空实现）、`DesktopWorkspace.kt` 的 `ResizeHandle(backdrop, line?, ...)`（视觉 1dp 发丝线、命中区 10dp、悬停 / 拖出 3×56dp 圆角竖条、只在 `onDragEnd` flush 一次；2026-12-15 v4 前是浮纸之间的透明 9dp 纸缝）。
*教训*：`pointerInput(density)` 的手势块在重组时**不会重建**，块里直接捕获 `onDelta`/`onDragEnd` 会一直读到首次组合时的宽度，表现为「拖不动、不累积」；回调必须经 `rememberUpdatedState` 转发。

**D32 多标签页：选「详情区顶部一条可滚动标签条」，否「每个笔记一个窗口」或「列表直接切换不留痕」。**
理由：桌面编辑器的心智是「先开着，回头再切」；列表切换会丢上下文，独立窗口又会把任务栏塞满。标签只承载**已打开**的笔记/文档，列表仍负责「打开」这个动作。
*实现*：`DesktopWorkspace.kt` 的 `DesktopTab { Note(id) / Page(path) / Draft(composerKey) }`；打开列表项 `activate()` 一次，重复打开只切不新增；`×` 或 `Ctrl+W` 关闭，关闭当前项时回落到最后一个；保存草稿后把 `Draft` 标签原位换成 `Note(id)`；删除笔记时关掉对应标签。
*取舍*：标签不持久化（重启回到「自动选中最新笔记」）；标签上限未设——超过一屏可横向滚动。

**D33 多窗口：选「主窗口 + 若干附加窗口，每个窗口一条命令总线」，否「进程级单总线」或「每窗口一条菜单栏」。**

*实现*：`main.kt` 的 `DesktopWindowSession(id, bus, primary)` 列表用 `remember { mutableStateOf(listOf(primary)) }` 持有（**必须用稳定的状态持有对象**：早期写成 `var sessions by remember { mutableStateOf(...) }`，菜单/effect 里捕获的是旧 delegate，写进去的窗口会在下一次组合被丢掉）；每个窗口 `Window(decoration = WindowDecoration.Undecorated(), onKeyEvent = { handleWindowKeyEvent(it, session.bus) })`，`Column { PlumeTitleBar(...) ; Box(weight 1f) { App(commands = session.bus.commands, handleExternalDrafts = session.primary) ; CloseRequestDialog(...) } }`；附加窗口关闭即销毁。
*取舍*：进程级单总线会让一次 `Ctrl+N` 在每个窗口各开一份草稿；每窗口各渲染一条自己的自绘顶栏后，菜单命令天然按窗口分发（2026-12-15 前原生 `MenuBar` 只挂主窗口，附加窗口靠键盘兜底）。
*代价*：多窗口共享同一个 `AppContainer`（同一条 SQLite 连接），`DesktopShell` 只跟踪主窗口的几何与关闭三态；附加窗口的位置不持久化。

**D34 自绘窗口顶栏（2026-12-15，v4；2026-12-17 v5 统一配色）：选「`WindowDecoration.Undecorated()` + Compose 顶栏 `PlumeTitleBar`」，否「继续用 AWT 标题栏 / `MenuBar`」。**
理由：系统浅蓝标题栏与 AWT 菜单条既不能换色，也与新视觉割裂；自绘后应用台面从窗口顶部开始就是自己的。顶栏 40dp；v4 时是独立墨色 `#171614`，v5 起 `chromePalette()` 让浅色顶栏 = 画布 `#EFEAE1`（`onSurface` 字、`outlineVariant` 发丝线），与浅色侧栏 `SideRail.background` 连成同一块暖色顶边；深色主题仍是 `#171614` 暗色顶边 + `#F0EBE1` 字。
*实现*：`desktopMain/ui/PlumeTitleBar.kt`（`PlumeTitleBar` / `ChromeMenu` / `ChromeMenuItem` / `ChromePalette` / `chromePalette()` / `LocalChromePalette` / `TitleBarHeight` / `Modifier.chromeDrag`）；`main.kt` 的 `buildChromeMenus` 定义 文件 / 编辑 / 视图 / 帮助 四组（文件：新建笔记、保存、新窗口、设置、打开数据目录、退出；编辑：搜索、返回；视图：笔记、信息栏、百科；帮助：数据存放在哪里），下拉用 Material3 `DropdownMenu` + `scheme.surface`。
*代价（已知边界，未做交互验证）*：系统右键菜单（还原 / 移动 / 大小 / 关闭）、Aero Snap 与 Win+方向键、任务栏跳转列表 / 缩略图按钮不再可用；移窗靠 `chromeDrag` 手动改窗口位置（最大化时起拖先还原为浮动再跟随鼠标）；双击标题栏切换最大化 / 还原；四边缩放不再有系统命中区（本轮未补自绘缩放边）；窗口级快捷键改由 `handleWindowKeyEvent` 主责。`PlumeTitleBar` 最外层必须先 `Box(height(40.dp))` 再包 `PlumeTheme`，否则 `PlumeTheme` 内 `fillMaxSize` 的 Surface 会吃掉整个窗口高度。
*为什么没保留原生标题栏*：用户明确反馈「文件、菜单、视图、帮助那一栏以及抬头的标题栏那里感觉有点丑，重新画一下」。

**2026-12-17 修正：拖动顶栏移窗抖动。** 根因：旧 `chromeDrag` 把每帧 `detectDragGestures` 的 `dragAmount` 累加到 `window.location`；窗口跟着指针移动后，指针在窗口内的相对坐标被反向改写，下一帧的增量随之反向，形成「追—超—退」的反馈回路。改法：`onDragStart` 用 `java.awt.MouseInfo.getPointerInfo().location` 记下屏幕绝对指针位置，首帧拖动时记下 `window.location` 作为锚点，此后 `window.location = Point(base.x + pointer.x - from.x, base.y + pointer.y - from.y)` —— 位置只由「按下时窗口位置 + 指针屏幕总位移」决定，与窗口自身位移解耦，不再累加增量；最大化起拖仍先还原为浮动并清空锚点，下一帧再重新取锚点。2026-12-17 用 Win32 鼠标事件合成拖动做回归：从 1360×840 窗口顶栏空白处水平拖 200px（20 步、每步 10px），`GetWindowRect` 逐步读到的窗口左缘为 100→110→…→290（1:1 单调、无回退）；反向斜拖 15 步（-150,+60）窗口左缘 / 顶缘同步线性变化；双击顶栏最大化到 2560×1440、再双击还原回 1360×840，还原后继续拖动仍 1:1 跟手。仍未验证：顶栏下拉菜单、三个窗口钮、四边缩放、分栏手柄。


---

## 6. 状态与存储

### 6.1 `DesktopPrefs`（`java.util.prefs`，节点 `com.asd.plume`）

沿用旧实现的节点名以兼容已写入的值；选 prefs 而非「数据目录里自建 json」，是因为它本来就是本项目存窗口习惯的地方、随用户配置漫游，不需要跟数据目录一起备份。

| 键 | 类型 | 缺省 | 说明 | 本期是否使用 |
| --- | --- | --- | --- | --- |
| `window.valid` | boolean | false | 是否曾成功保存过几何 | ✅ |
| `window.x` / `window.y` | int（px） | 居中 | 非最大化时的正常位置 | ✅ |
| `window.width` / `window.height` | int（px） | 480×820 | 非最大化时的正常尺寸 | ✅ |
| `window.maximized` | boolean | false | 启动时是否最大化 | ✅ |
| `close.behavior` | string | `ask` | `ask` / `minimize` / `quit`；未知值回落 `ask` | ✅ |
| `assoc.prevDefault` | string | 空 | 注册前 `.md` 的默认值，反关联时还原用 | ✅ |
| `assoc.prompt` | string | — | 预留给「首启动是否询问关联」，**本期未使用** | — |
| `open.lastDir` | string | 用户主目录 | 预留给打开文件对话框，**本期未使用** | — |
| `pane.sidebar` | int（dp） | 228 | 左导航宽度，180–320 | ✅ |
| `pane.list` | int（dp） | 344 | 中间列表宽度，280–560 | ✅ |
| `pane.inspector` | int（dp） | 272 | 右侧信息栏宽度，220–420 | ✅ |

### 6.2 窗口几何存取

| 时机 | 动作 |
| --- | --- |
| 启动 | `startupWindow()` 读 prefs → 像素 bounds ÷ 主屏 scale → `rememberWindowState`；`attachWindow` 里 `restoreGeometry()` 做工作区校验与两段式恢复（先尺寸后位置，最大化最后） |
| 移动 / 缩放 | `componentMoved` / `componentResized` → 若可见且非最大化且非最小化 → 记 `lastNormalBounds` |
| 关闭 / 隐藏 / 退出 | `saveGeometry()`：最大化存 `lastNormalBounds`，否则存当前 bounds；写 `window.*` 与 `window.maximized` |
| 校验规则 | `WindowGeometry`：宽高夹到 `[MIN, 工作区×90%]`；与所有屏工作区交集 <25% → 主屏居中；无保存尺寸 → 主屏居中 |

> 验收结论（t9）：越界、正常、最大化三种存储状态均按上表规则恢复，实测值见 D22 的结论。

### 6.3 数据目录中的外壳文件

| 文件 | 内容 | 生命周期 |
| --- | --- | --- |
| `%APPDATA%\ASD\Plume\instance.lock` | 空文件，只用来加 `FileLock` | 长期存在（锁由 OS 随进程释放） |
| `%APPDATA%\ASD\Plume\instance.json` | 首实例控制端口信息（见 §4.3 字段表） | 启动时原子写，退出 / `cleanupForShutdown` 时删（仅 token 匹配时删） |
| `%APPDATA%\ASD\Plume\assoc-backup\dot-md-<时间戳>.reg` | 注册前 `.md` 子树的 `reg export` | 每次真实执行关联都会新增一份，需手动清理 |
| `%APPDATA%\ASD\Plume\assoc-backup\Plume.md-<时间戳>.reg` | 注册前 ProgID 子树的 `reg export` | 同上 |

`--status` 输出示例（结构）：

```
羽记文件关联状态（HKCU\Software\Classes）
  程序路径："C:\Users\<user>\AppData\Local\Plume\Plume.exe" "%1"
  ProgID Plume.md：已登记
  「打开方式」列表：已包含羽记
  .md 当前默认值：Plume.md（羽记是实际默认）
  用户选择（UserChoice，只读）：Typora.md → 双击实际会走这个程序
  提示：Windows 已记住用户选择，羽记不会去抢占；如需默认请右键 .md →「打开方式」→「选择其他应用」。
```

### 6.4 构建声明

| 项 | 值 |
| --- | --- |
| `nativeDistributions.modules` | `java.sql`、`jdk.unsupported`、`jdk.charsets`、`jdk.localedata`、`java.management`（SQLDelight 需 `java.sql`；charsets / localedata / management 见 §5.4 D20 的状态说明） |
| `nativeDistributions.windows` | `iconFile = icons/plume.ico`、`menuGroup = 羽记`、`shortcut`、`dirChooser`、`perUserInstall`、`upgradeUuid`、`console = false`、`fileAssociation("md", "text/markdown", "羽记 Markdown")` |

---

## 7. 实施阶段与状态

| 阶段 | 内容 | 状态 |
| --- | --- | --- |
| **P0** 外壳骨架 | `DesktopPrefs`、`WindowGeometry`、`ClosePolicy`、关闭对话框、`TrayController`、`quitApp()` + shutdown hook | ✅ 已实现；R1 spike 成立（隐藏后进程存活） |
| **P1** 单实例 + 打开 `.md` | `SingleInstance`、`ControlProtocol`、`DesktopArgs`、`MarkdownImport`、`DraftRequests`、拖拽 | ✅ 已实现（拖拽在 P3 补，见下） |
| **P2** 文件关联 | `FileAssociationRegistrar`（六键 + 备份 + 对称回滚）、CLI、两个 `.cmd`、安装版 `fileAssociation(...)` | ✅ 已实现；**首启动询问 / 设置开关未做** |
| **P3** 交互范式 | 卡片右键菜单 + 删除二次确认、状态栏、保存后停留、拖拽、`Ctrl+Q` / `Ctrl+Shift+D` | ✅ 已实现；编辑器右键菜单、`Ctrl+O`、`F1`、空状态文案未做 |
| **验收** | 独立复跑（构建 + 单测 + 真机） | ✅ 通过：三端构建 + `desktopTest` 208/0 + 真机复跑（D22 几何、D20 GBK、关联回滚、单实例转发） |

**依赖关系**：P1 依赖 P0 的 `DesktopPrefs` 与 `quitApp()`；P2 依赖 P1 的 argv 解析与单实例；P3 与前三阶段无强依赖。

---

## 8. 风险与缓解（含实际结果）

| 编号 | 风险 | 结果 / 缓解 |
| --- | --- | --- |
| R1 | `isVisible=false` 后 Compose `application` 是否存活 | **已验证成立**：隐藏唯一窗口后心跳持续 65s、可从 EDT 恢复显示；未降级到 `isMinimized` |
| R2 | 混合 DPI 下窗口恢复偏移 | 两段式恢复 + 工作区校验；**已修复并复验**：越界存储值回落主屏工作区（100% → `1040,334,480×820`；125% → `784,185,594×875`），正常值逐像素一致（D22） |
| R3 | 安全软件拦截回环端口或 `reg.exe` | 失败都有明确提示（`ok=false` + reason），不静默；未实现「目录请求队列」降级（D11 备选） |
| R4 | 首实例卡在模态对话框时聚焦被挡 | 转发仍返回 `ok`，首实例关闭对话框后处理草稿；文档已写明 |
| R5 | `plume.ico` 只有 256px，任务栏小图标偏糊 | 托盘走 `icon.png`（D1），与 ico 无关 |
| R6 | `UserChoice` 已存在 → 双击仍打开别的程序 | **已实测**：本机 `UserChoiceLatest` 指向 Typora，双击仍开 Typora；文案指引用户「始终使用」 |
| R7 | MSI 构建缺 WiX | 关联与外壳不依赖 MSI；便携版先验收 |
| R8 | 卸载后注册表残留 | `unassociate-windows.cmd` 随时可清理；`--status` 可核对；安装器卸载不自动反注册 |
| R9 | `.md` 编码判断失败 | **已修复并复验**（t9）：`jdk.charsets` / `jdk.localedata` / `java.management` 已进 `modules`；GBK 正文正确，失败时编辑器出横幅且不新增草稿（D20） |
| R10 | 保存后停留影响既有流程 | 只作用于桌面分支；单测覆盖「新建 → 保存 → 再保存」不重复插入 |

---

## 9. 验证方式

### 9.1 单元测试（`composeApp/src/desktopTest/kotlin/com/asd/plume/shell/`）

| 测试 | 覆盖 |
| --- | --- |
| `ClosePolicyTest` | ask / minimize / quit × 托盘可用 / 不可用 的完整决策表 |
| `WindowGeometryTest` | 越界回落、部分可见（25% 阈值）、宽高 clamp 到 90%、最小尺寸随 scale（380×560 / 475×700 / 570×840） |
| `DesktopArgsTest` | `--open a.md`、裸路径、多路径、`--open=`、`--report`、`--dry-run`、超 8 个、未知参数 |
| `ControlProtocolTest` | 编解码往返、token 不符、版本不符、超长行、嵌套与非法形状的拒绝 |
| `SingleInstanceTest` | 真起两个实例：锁互斥、`instance.json` 原子写、转发 `focus` / `open`、释放后第二个能拿到锁 |
| `MarkdownImportTest` | 标题推导、UTF-8 BOM、UTF-16 BOM、GBK 回退、空文件、超 8 MB、不存在、去重 |
| `FileAssociationRegistrarTest` | 六条键的命令形状、`"<exe>" "%1"`、绝不写 `java.exe`、不覆盖已有默认值、备份与对称还原 |
| `DropFilesTest` | 真实存在的 `.md`/`.markdown` 通过，目录 / 不存在 / 其他扩展名被拒，去重与计数 |
| `DesktopShellTest` | 关闭三态、`quitApp()` 幂等（只执行一次、释放锁、删 `instance.json`）、打开请求、缺文件、未就绪 |
| `DesktopPaneWidthsTest` | 默认值在区间内、越界夹取、合法值原样保留、连续拖拽停在 320dp、信息栏加宽到 392dp |

**口径**：最终验收用 `./gradlew :composeApp:desktopTest --rerun` 全量执行得到 **213 tests / 0 failures**（含面板宽度 5 例）（JUnit XML 汇总；含共享与外壳用例）。2026-12-16 起新增 `NavigatorTest` 3 例，当前全量 **31 个测试类 / 216 tests / 0 failures**（见 [ui-polish.md](ui-polish.md)）。
过程中各阶段分别报告过 153 / 161 / 184 / 208 的不同数字（每次修复都新增用例），以**最终 213** 为准，D22 / D20 的修复用例已包含在内。

### 9.2 手工走查矩阵

> 记录来自验收轮 t5 与复跑轮 t9（2026-12-03）的真机走查；D22 与 D20 已复验通过（结论见各自决策条）。
> 未覆盖项与 §10.1 的已知限制一一对应，仍按「未验证」对待。

| 维度 | 已完成 | 未覆盖 |
| --- | --- | --- |
| 系统 | Windows 11（26300 附近版本） | **Windows 10 22H2 真机不可得** |
| 缩放 | 100%、125%（越界恢复实测值见 D22） | **150%** |
| 显示器 | 双屏（5120×1440 总宽） | **混合 DPI 双屏**、拔掉副屏后启动 |
| 托盘 | 图标出现、关闭到托盘后进程存活、再启动唤出、溢出区 | **托盘右键 → 退出**（AWT 托盘菜单不吃合成事件） |
| 关闭 | ask 弹窗、minimize 隐藏、quit 真退出并删 `instance.json` | **在对话框里点「退出」**（需人工点一次，见 §10） |
| 关联 | 注册六键、双击、转发、`--unassociate` 回滚、`--status` 前后对比、`.cmd` dry-run 与实跑 | 有 `UserChoice` 时的「双击即开羽记」 |
| 文件 | UTF-8、**GBK**、含中文与空格的路径、第二实例转发 | UTF-16 BOM、空文件、超 8 MB |
| 单实例 | 正常转发、首实例隐藏时双击、**转发失败（t10：`--open 不存在.md`，exit=2，214 ms，无残留进程、无模态框）** | 首实例卡死（调试器挂起）、崩溃后重启 |

截图归档在 `docs/screenshots/`：

| 截图 | 内容 |
| --- | --- |
| `docs/screenshots/windows-shell-close-dialog.png` | 关闭询问对话框（「关闭羽记」+「记住我的选择」+ 三按钮） |
| `docs/screenshots/windows-shell-tray.png` | 通知区域里的羽记托盘图标（125% 缩放，Win11） |
| `docs/screenshots/windows-shell-markdown-draft.png` | `--open` / 双击 `.md` 后的编辑器：标题为文件名、状态栏「尚未保存 · 来自 …with space.md · 32 字」 |
| `docs/screenshots/windows-shell-dpi-125.png` | 125% 缩放下的双屏布局与窗口比例 |

**没有**托盘右键菜单的截图：菜单是 AWT 原生 `PopupMenu`，需要真实点击托盘图标，本机自动化拍不到（见 §10）。托盘菜单项清单以 `TrayController.kt` 与 §3.2 为准。

### 9.3 构建与回归

```bash
# 单测（JVM 目标）
./gradlew :composeApp:desktopTest

# 便携版（无安装器，托盘 / 单实例 / 关联 CLI 都在这里验证）
WIX_PATH="<任一已存在目录>" ./gradlew :composeApp:createDistributable -Pcompose.desktop.application.downloadWix=false
# 产物：composeApp/build/compose/binaries/main/app/Plume/Plume.exe

# 其他端不回归
./gradlew :androidApp:assembleDebug
./gradlew -p harmony :shared:publishDebugBinariesToHarmonyApp
```

- `packageMsi` 需要 WiX 3.11，本机不可得，**不作为验收门槛**；`fileAssociation(...)` 这条安装版路径因此**未验证**（`app-image` 也不支持该选项，所以便携版产物里看不到安装器写的关联）。
- 插件签名核实：`AbstractPlatformSettings` 上有 `fileAssociation(...)` 扩展 DSL 方法，`AbstractJPackageTask` 上有 `fileAssociations` 属性（任务属性，不是 DSL 块）。
  核实方法是 `javap` 该 jar 的类（jar 在 Gradle 缓存里，路径随构建机不同，不写进文档以免失效）；本仓库 `composeApp/build.gradle.kts` 的注释记录了这一结论。

> 验收结论（t9 / t10，2026-12-03）：`desktopTest --rerun` **208 / 0**；`createDistributable` 便携版启动、托盘、单实例与关联注册/回滚全部通过；
> `:androidApp:assembleDebug` 与 `-p harmony :shared:publishDebugBinariesToHarmonyApp` 均 OK。MSI 仍未构建（§10.1 第 4 条），不作为验收门槛。

---

## 10. 边界与未实现

### 10.1 已知限制（需要用户或人工确认的行为）

1. **已有 `UserChoice` 时双击不会打开羽记**：Windows 11 上 `.md` 的默认程序由 `HKCU\Software\Microsoft\Windows\CurrentVersion\Explorer\FileExts\.md\UserChoice` / `UserChoiceLatest` 决定，
   应用**不会也不能**写它（D16）。若该值已指向 Typora、VS Code 等第三方（本机实测 `UserChoiceLatest` 指向 `Typora.md`），双击会沿用用户已有的选择；
   本功能的「双击 → 草稿」需用 `Plume.exe --open "C:\a.md"`、命令行传参，或在**尚无 UserChoice** 的 Win10 场景验证。
   羽记只保证出现在「打开方式」列表里（#4 / #6 键）；用户要设为默认，需在「打开方式」里勾选「始终使用……」（等于系统自己写 UserChoice）。
2. **两处「点退出」无法自动化验证**：① 托盘右键菜单 →「退出」；② 关闭对话框 →「退出」。AWT 原生托盘菜单不吃合成事件（`TrackPopupMenuEx` / `PostMessage` 驱动不了；顶栏菜单 2026-12-15 起改为 Compose `DropdownMenu`，不再是 AWT 菜单），
   托盘图标也不在 UI Automation 树里，自动化只能拍到图标本身。这两条请人工点一次；替代证据分三层：
   ① `TrayController.kt` 里「退出」菜单项的 `ActionListener` 直接调 `Actions.quit()` → `DesktopShell.quitApp()`，与菜单「退出」/`Ctrl+Q` 是同一入口；
   ② `quitApp()` 的清理顺序与幂等性由 `DesktopShellTest` 覆盖；
   ③ `close.behavior=quit` 时点 X 的 WM_CLOSE 路径会真退出并删 `instance.json`（t5 已实测）。
3. **Win10 真机与 150% DPI 本机不可覆盖**：本机是 Win11、显示 100% / 125%；D21/D24 的结论按 API 面推导，未在 Win10 实机走查。
4. **MSI 未构建，安装版只验证到 DSL 声明**：本机没有 WiX 3.11，`packageMsi` 起不来；`fileAssociation(...)` 只验证到「Gradle DSL 接受该参数 +
   `javap` 能看到插件方法签名」，安装器实际写注册表的那一半没有实跑。本期端到端验证过的只有便携版（app-image + 应用内 `reg.exe`）。

### 10.2 设计里有、本期未实现

| 项 | 现状 |
| --- | --- |
| 设置页「桌面」分组（关闭行为下拉、关联开关与状态）、`DesktopShellSettings` 注入（D30） | 未实现；关闭行为只能靠 prefs 键调整 |
| 首启动询问「是否关联 `.md`」与 `assoc.prompt` | 未实现；入口只有 CLI 与两个 `.cmd` |
| 菜单「打开 Markdown 文件…」（`Ctrl+O`）与 `F1` 关于 | 未实现（AWT `FileDialog` 行为清单见 §3.6，供将来实现时参考） |
| 编辑器右键菜单（复制 / 粘贴 / 全选 / 插入图片） | 未实现（卡片右键菜单已实现） |
| 空状态补一句「也可以把 .md 文件拖进来」 | 未实现 |
| 单实例「目录请求队列」降级（R3 备选） | 未实现 |
| 安装版 MSI 的「装完即关联」 | 构建声明已加，但本机无 WiX 未验证 |

### 10.3 设计边界（保持）

- **`.md` 不是文档本体**：编辑的是导入副本，原文件不会被回写；双向绑定留待后续特性。
- **百科页始终只读**：`.md` 不会路由到 `WikiPageScreen`。
- **不做**：macOS / Linux 托盘、自动更新、Windows 通知、文件系统监视（多窗口已于 2026-12-15 实现；标题栏改为自绘，见 D34）。
- **已知不完美**：Explorer 重启后托盘图标可能需要重新打开应用才恢复；`assoc-backup\` 目录不会自动清理；自绘顶栏后失去系统右键菜单 / Aero Snap / 四边缩放命中区（D34）。

---

## 附录 A · 决策清单（摘要与实现状态）

| 编号 | 主题 | 选 | 否 | 实现状态 |
| --- | --- | --- | --- | --- |
| D1 | 托盘图标 | 运行时缩放 `icon.png` | 从 `plume.ico` 提取 | ✅ |
| D2 | 点击语义 | 左键单击 = 显示窗口，双击幂等 | 左键弹菜单 | ✅ |
| D3 | 托盘菜单 | 5 项，复用 `AppCommand` | 托盘专属命令 | ✅ |
| D4 | 无托盘 | 降级为关闭即退出 | 硬隐藏窗口 | ✅ |
| D5 | Explorer 重启 | 失败不阻塞，依赖再次打开 | 监听并重建图标 | ✅（限制） |
| D6 | 关闭三态 | ask / minimize / quit + 记住 | 每次问 / 默认最小化 | ✅ |
| D7 | 询问对话框 | Compose `AlertDialog` | AWT `Dialog` | ✅ |
| D8 | 退出通道 | 唯一 `quitApp()` | 只隐藏窗口 | ✅ |
| D9 | 后台数据库 | 保持连接 | 隐藏即关库 | ✅ |
| D10 | 保存行为 | 保存后停留（仅桌面） | 保存即返回列表 | ✅ |
| D11 | 单实例选型 | 文件锁 + 回环 TCP | 纯锁文件轮询 / 命名管道 / 固定端口 | ✅ |
| D12 | 协议 | 单行 JSON + token + 版本 | 裸文本 | ✅ |
| D13 | 卡死自愈 | 不夺锁、不杀进程、原地重试 | 强杀首实例 | ✅ |
| D14 | 多会话 | 跨会话提示并退出 | 跨会话转发 | ✅ |
| D15 | 关联实现 | 应用内 `reg.exe` 写 HKCU + 安装版 `fileAssociation(...)` **方法** | `fileAssociations { }` 块 / 只依赖 jpackage | ✅ 代码；MSI 未验证 |
| D16 | 注册表边界 | 只写 ProgID / `OpenWithProgids` / `Applications` | 写 `UserChoice` 抢默认 | ✅ |
| D17 | 两形态 | 安装器声明 + `.cmd` 转发到应用内 CLI | 安装即静默关联 | ⚠️ 首启询问与设置开关未做 |
| D18 | 参数 | `--open` + 裸路径 + CLI 子命令 + `--report` | 只认单一形式 | ✅ |
| D19 | `.md` 语义 | 导入为未保存草稿 | 文件即文档、编辑回写 | ✅ |
| D20 | 编码 | UTF-16 BOM → UTF-8 → `native.encoding` → GB18030 | 一律 UTF-8 | ✅ 已复验（GBK 正文正确；失败有横幅且不新增草稿） |
| D21 | API 面 | JVM 17 编译 ∩ JDK 21 运行时 | 见到新 API 就用 | ✅ |
| D22 | 几何存储 | AWT 像素 bounds + 工作区校验 | Compose Dp 位置 | ✅ 已修复并复验（越界回落主屏；正常值逐像素一致；最大化 `showCmd=3`） |
| D23 | 最小尺寸 | 按 DPI 换算并重设 | 写死 380×560 px | ✅ |
| D24 | Win10 清单 | 逐条走查 | 假设与 Win11 一致 | ⚠️ Win10 真机不可得 |
| D25 | 菜单/快捷键 | 一一对应，统一进命令 | 只留菜单项 | ✅（`Ctrl+O` / `F1` 未做） |
| D26 | 右键菜单 | Compose `DropdownMenu` | AWT `ContextMenuArea` | ✅ 卡片；编辑器未做 |
| D27 | 拖拽 | AWT `DropTarget` | Compose 拖拽 API | ✅ |
| D28 | 状态栏 | 全平台统一 | 仅桌面 | ✅ |
| D29 | 空状态 | 补一句文案 | 桌面专属引导页 | ⚠️ 未做 |
| D30 | 设置注入 | 可空 `DesktopShellSettings` | 往 `AppSettings` 堆字段 | ⚠️ 未做 |
| D31 | 面板宽度 | 拖拽 + prefs 存 dp | 固定宽 / 存像素 | ✅ |
| D32 | 多标签页 | 详情区顶部可滚动页签 | 每笔记一窗口 / 不留痕 | ✅ |
| D33 | 多窗口 | 主窗口 + 附加窗口，各一条命令总线 | 进程级单总线 | ✅ |
| D34 | 窗口顶栏 | Compose 自绘 `PlumeTitleBar`（Undecorated） | AWT 标题栏 + `MenuBar` | ✅ 截图验证；菜单下拉 / 拖拽 / 缩放未交互验证 |

## 附录 B · 参考资料

- Java Tutorials · System Tray：<https://docs.oracle.com/javase/tutorial/uiswing/misc/systemtray.html>
- jpackage `--file-associations` 与 Windows 文件关联：<https://docs.oracle.com/en/java/javase/21/jpackage/support-application-features.html>
- Compose Multiplatform 原生分发（Windows 选项）：<https://kotlinlang.org/docs/multiplatform/compose-native-distribution.html>
- Windows ProgID 与「打开方式」：<https://learn.microsoft.com/windows/win32/shell/fa-progids>
- JetBrains/compose-multiplatform#773（文件关联需求与插件支持情况）：<https://github.com/JetBrains/compose-multiplatform/issues/773>

## 11. 评审决议（captain，2026-12-02）

设计与实施以本节为准，与上文冲突时以本节为准。

| # | 问题 | 决议 | 结果 |
| --- | --- | --- | --- |
| 1 | R1 spike：窗口 `isVisible=false` 后 Compose application 是否存活 | 必须先做；不成立才降级为 `isMinimized` | ✅ 成立，未降级 |
| 2 | D10「保存后停留」是否改移动端 | **仅桌面生效**，不得改 commonMain 的默认返回行为与既有断言 | ✅ 按 `isDesktopPlatform` 分支实现 |
| 3 | 便携版校验需写 HKCU | 允许一次，但只写 `OpenWithProgids` 与 ProgID，绝不写 `UserChoice`；写前 `reg export` 备份、写后 `--unassociate` 复原并给出 `reg query` 前后对比 | ✅ 已执行并回滚，UserChoice 全程未写 |
| 4 | MSI/WiX 是否作为验收门槛 | 不作为门槛；但必须声明文件关联 | ✅ 已声明（**方法** `fileAssociation(...)`） |
| 5 | 文档同步节奏 | 设计与实现分开提交；本特性文档由实现完成后统一更新为「已实现」 | ✅ 已完成：本文更新为「已实现（t9 / t10 复验通过，208 tests）」（t6，2026-12-03） |

# 桌面三栏工作区（Windows / macOS / Linux）

> 状态：✅ 已实现（`desktopTest` 31 个测试类 / 216 tests / 0 failures）。2026-12-16 桌面改为 **v4「暖纸纸面 + 自绘顶栏」**，2026-12-17 **v5「统一暖色」** 把侧栏与自绘顶栏也收进同一族暖色：浅色侧栏 / 顶栏 = 画布 `#EFEAE1`，与暖沙索引纸 `#F7F3EB`、暖白稿纸 `#FFFEFB` 连成一条明度台阶，不再有深色墨栏；深色主题仍用暗色阶（侧栏 `#141311`、顶栏 `#171614`、稿纸 `#1D1B18`）。去掉浮起的 `PaperSheet` 与原生标题栏 / `MenuBar`（详见 [ui-design-system.md](ui-design-system.md) 与 [ui-polish.md](ui-polish.md)）。四屏 1440×900 截图（含深色）已重拍。
>
> 关联文档：[windows-desktop-shell.md](windows-desktop-shell.md)（托盘 / 单实例 / 文件关联）、
> [windows-desktop.md](windows-desktop.md)（打包与数据目录）、[ui-design-system.md](ui-design-system.md)（设计令牌）。

## 1. 目标

Windows 版不再复用手机端的「单页 + 底部 Tab」交互，而是按桌面软件的一般范式提供
**常驻三栏**工作区：左侧导航、中间列表、右侧详情，并允许右侧再加一条可开关的信息栏。

判定标准（用户视角）：

1. 打开窗口即可看到「导航 / 列表 / 详情」，不需要先点进某个页面。
2. 切换导航、筛选标签、切换知识网络都不离开窗口，也不丢当前详情。
3. 详情区不提供「返回」按钮 —— 关掉详情只是取消选中，不是离开页面。
4. 右侧信息栏可随时开关，状态不打断编辑。

## 2. 用户可见行为

| 区域 | 行为 |
| --- | --- |
| 顶栏 40dp（自绘） | `PlumeTitleBar`，配色由 `chromePalette()` 跟随主题：浅色 = 画布 `#EFEAE1` + `onSurface` 字 + `onSurfaceVariant` 菜单字 + `outlineVariant` 发丝线，与侧栏连成同一块暖色顶边；深色 = 暗色顶边 `#171614`。`BrandMark` 20dp + 「羽记」13sp 半粗字距 2sp + 发丝分隔 + 菜单钮「文件 / 编辑 / 视图 / 帮助」（26dp 高、6dp 圆角，悬停/展开 5.5% 墨色浅底）；右侧三个 46dp 宽窗口钮（最小化 / 最大化-还原 / 关闭，关闭悬停红 `#C4423C`）；品牌区与空白区可拖拽移窗、双击最大化 / 还原。不再有系统浅蓝标题栏与原生菜单条 |
| 左导航 228dp（侧栏） | 随主题：浅色 `#EFEAE1`（= `background`，与画布 / 顶栏同色）、深色 `#141311`（比稿纸 `#1D1B18` 再沉一档）平铺到窗口底。顶部一行（v6 起无品牌行）：`SidebarNewNoteButton`（v7 起为白纸卡：`surface` 白底 + 发丝线 + 墨色字 + 靛蓝小加号 + 右侧 `Ctrl N` 提示，与列表头「新建」同一动作）+ 折叠键并排；导航三项 `RailRow`（笔记带计数 / 百科 / 设置），浅色选中 = `surface` 白卡 + 发丝边 + 左侧 2.4×14dp 主色短竖线 + 主色字（深色沿用 9% 白墨 + 浅靛线）；小节标签 `RailLabel`「标签」「知识网络」（共用一段可滚动区）；底部 1dp `outlineVariant` 分隔线 + 引用图谱、结构体检、3D 知识网络（`RailRow`）。**没有「新建笔记」分组** |
| 中列表 344dp（索引纸） | 暖沙 `#F7F3EB`（深色 `surfaceContainerLow`）平铺台面。56dp 栏头：16sp 半粗标题 + 安静数字 `DesktopCount` + 信息栏开关（ⓘ）+「+ 新建」靛蓝胶囊（仅笔记）；38dp 搜索框（`surfaceContainer` 暖浅底，聚焦回 `surface` + 主色描边 + 3dp 光环）；筛选条件收成一枚主色浅底小标签 + 「清除」；笔记行（13.5sp 标题 / 10.5sp 相对时间 / 12.5sp 两行摘要 / 最多 3 个沙色 `TagPill`）、文档行（26dp 类型色块 / 13.5sp 标题 / 11.5sp 摘要）；选中 = `surface` 白卡 + 发丝边 + 左侧 3dp 主色指示条 + 主色标题，悬停 4% 墨色浅底，行不画涟漪 |
| 右详情 自适应（稿纸） | 暖白 `surface` 平铺，顶上 40dp 页签条（激活 = 白底与正文连成一片 + 2dp 主色下划线 + 半粗字距；未激活透明底；关闭键仅激活/悬停出现）。笔记：工具栏 56dp（`DesktopSegmented` 编辑/预览 白滑块浅槽、删除、靛蓝「保存」胶囊）+ 阅读列（限宽 700dp、左右 40dp；正文 16sp/行高 29sp）+ 30dp 状态栏（主色小圆点 + 已保存 / 字数·`Ctrl+S`）；文档：56dp 头（Kind 徽标 + 缩略路径 + 分享）、700dp 阅读列（标题 30sp 半粗 + 18sp 副题 + 12.5sp 日期 + 沙色 `TagPill`，正文 `bodyLarge`）、引用来源（页码 `p.26` 单行不折行，行可点击跳转）、被引用；未选中时显示 380dp 空态（圆底图标 + 标题 + 一行说明 + 浅底快捷键提示胶囊） |
| 信息栏 272dp（索引纸） | 与列表同为索引纸，中间 1dp 发丝线分隔。56dp 标题「信息」+ 关闭；笔记：三列统计（19sp 数字：字符 / 标签 / 段落）+ 发丝键值行（更新时间、标识）+ 沙色标签胶囊；文档：三列统计（文档 / 引用边 / 网络）+ 当前文档标题/路径/Kind + 引用与被引用条数；设置页不显示 |
| 设置页 | 不参与三栏挤压，整页铺 `surface` 稿纸；居中 760dp 列（padding 40/36）：30sp 标题「设置」+ 13sp 副标「偏好、数据位置与版本信息。所有内容只保存在这台电脑上。」+ 5 个行式设置项 + 发丝线（主题分段、减少动态效果分段、数据位置、文件关联、关于）；值用浅底 mono 小胶囊；本页不显示页签条与列表 |
| 首次进入 | 自动选中最新一篇笔记，避免右栏空白像「没加载完」 |
| 折叠侧栏 | 侧栏收起后列表头出现「展开」按钮；折叠状态只在本次会话内保留 |
| 分栏宽度 | 台面之间只有 1dp 发丝线，分栏手柄命中区宽 10dp（`handleWidth = 10dp`，线两侧各 5dp）：静止时只看得到线，悬停/拖动才浮出 3×56dp 圆角竖条（浅色一律 `primary`；深色侧栏上用浅靛 `#9AA3FF`）；拖动即改宽，松手立刻记入 `pane.sidebar/list/inspector`，重启恢复（默认 228 / 344 / 272dp）；窗口变窄时按「先压信息栏、再压列表」收缩，保证正文至少 440dp |
| 多窗口 | `Ctrl+Shift+N`（或「文件 → 新窗口」）再开一个窗口，两个窗口共享同一份数据、各自的标签条；每个窗口都渲染自己的自绘顶栏（`PlumeTitleBar`），菜单命令经各窗口自己的命令总线分发 |
| 多标签页 | 详情区顶部一条 40dp 页签：打开过的笔记/文档各占一格，激活为 `surface` 白底（与正文连成一片）+ 半粗 `onSurface` 文字 + **下沿 2dp 主色下划线**；未激活透明底 + `onSurfaceVariant`；`×` 只在悬停或激活时出现（固定占位防抖动），`Ctrl+W` 关闭；关闭当前项回落到最后一个；保存草稿后标签原位换成笔记标题 |

快捷键沿用外壳层：`Ctrl+N` 新建、`Ctrl+S` 保存、`Ctrl+F` 搜索、`Ctrl+W` 关闭标签、`Ctrl+1/2` 切换笔记/百科、`Ctrl+Shift+N` 新窗口、
`Ctrl+I` 开关信息栏、`Alt+←` / `Esc` 返回、`Ctrl+Shift+D` 打开数据目录、`Ctrl+Q` 退出。

## 3. 代码设计

### 3.1 文件

| 文件 | 作用 |
| --- | --- |
| `composeApp/src/commonMain/kotlin/com/asd/plume/ui/desktop/DesktopWorkspace.kt` | 三栏骨架（`BoxWithConstraints` 响应式宽度）、状态（section/选中项/草稿/工具页）、三块平铺台面（侧栏 `SideRail.background`：浅 `background` / 深 `#141311`；索引纸 `#F7F3EB`（深色 `surfaceContainerLow`）；稿纸 `surface`）、`ResizeHandle(backdrop, line?, onDelta, onDragEnd)`（10dp 命中区 + 1dp 发丝线 + 悬停竖条）、`DesktopSidebar`（`RailRow` / `RailIconButton` / `RailLabel`）、`DesktopTabStrip` / `DesktopTabItem`（40dp，激活下划线用 `drawBehind` 画在页签底部）；`initialScreen: Screen = Screen.Notes` 供 `PLUME_START` 指定初始屏 |
| `…/ui/desktop/DesktopWorkspacePanes.kt` | `DesktopSectionView`、`DesktopListPane`（栏头 + `DesktopCount` + 搜索 + 主色浅底筛选标签 + `NoteRow` / `PageRow`）、`DesktopNotesDetail`、`DesktopInspector`（三列统计 + 发丝键值行）、`DesktopSettingsPane`（760dp 列 + 浅底 mono 值胶囊）、`DesktopEmptyDetail` |
| `…/ui/desktop/DesktopNoteEditor.kt` | `DesktopNoteEditorPane` 与工具栏 / 正文 / 状态栏、`DesktopSegmented`、`DesktopConfirmDialog` |
| `…/ui/desktop/DesktopWikiPane.kt` | `DesktopWikiPagePane(..., onOpenPage)`：限宽正文、引用/被引用行可点击跳转 |
| `…/ui/desktop/DesktopKit.kt` | 桌面「暖纸」层：`SideRail`（随主题的侧栏配色：浅色取 `background` / `onSurface` / `onSurfaceVariant` / `surface` / `primary` 与 `outlineVariant`；深色用 `#141311` / `#F0EBE1` / `#B9B1A3` / `0x17FFFFFF` / `#9AA3FF` / `#35312C`）、`RailRow`、`RailIconButton`、`DesktopRow`（`selectedContainer` / `selectedBorder` / `showIndicator`）、`DesktopSectionLabel`、`DesktopCount`、`DesktopIconButton`、`DesktopPrimaryButton`（唯一胶囊钮）、`DesktopSearchField`（38dp 暖浅底、10dp 圆角）、`ReadingColumn`（700/40）、`DesktopStat`、`DesktopKeyValue`；`PaperSheet` 已删除 |
| `composeApp/src/desktopMain/kotlin/com/asd/plume/ui/PlumeTitleBar.kt`（新） | 自绘顶栏：`PlumeTitleBar(windowState, window, darkTheme, menus, onClose)`、`TitleBarHeight = 40.dp`、`ChromePalette`（`chromePalette()` 跟随主题；浅色取 MaterialTheme 暖纸色阶，深色 = `darkChromePalette`，经 `LocalChromePalette` 下发）、`ChromeMenu` / `ChromeMenuItem`、拖拽 / 双击最大化 `chromeDrag`、`ChromeMenuButton`（Material3 `DropdownMenu`）、`ChromeWindowButton`（Canvas 线稿窗口钮） |
| `…/ui/wiki/MarkdownBody.kt` | 共用 Markdown 渲染：正文样式可注入（桌面传 bodyLarge）、表格按内容估宽 + 横向滚动 + 右侧渐隐 |
| `composeApp/src/desktopMain/kotlin/com/asd/plume/main.kt` | `WindowDecoration.Undecorated()` + `Column { PlumeTitleBar; Box(weight 1f) { App; CloseRequestDialog } }`；`buildChromeMenus(bus, openNewWindow, shell)` 构造四个 `ChromeMenu`（文件：新建/保存/新窗口/设置/打开数据目录/退出；编辑：搜索/返回；视图：笔记/信息栏/百科；帮助：数据存放位置）；`handleWindowKeyEvent(event, bus, shell)` 兜底窗口级快捷键（含 `Ctrl+Shift+D`、`Ctrl+Q`）；`onCloseRequest` 统一走 `requestClose`；`desktopStartScreen()` 读 `PLUME_START`（`wiki` / `graph` / `lint` / `settings` / `page`，`page` 可配 `PLUME_PAGE`） |
| `…/navigation/AppCommand.kt` | 新增 `AppCommand.ToggleInspector` |

### 3.2 为什么绕过 Navigator

手机端是栈式导航（`Screen` + `Navigator` + `BackDispatcher`），一次只呈现一件事；
桌面端三栏是**并列状态**（选中项、筛选、工具页），如果硬塞进 Navigator，会出现
「返回上一页」与「取消选中」两套语义打架的问题。因此：

```kotlin
if (isDesktopPlatform) {
    DesktopWorkspace(container = container, initialScreen = startScreen)
} else {
    AnimatedContent(targetState = navigator.current) { … }
}
```

- 桌面：不进入 Navigator；`Ctrl+1/2` 走 `AppCommands`，由工作区自己切换 section。
- 移动端（Android / iOS / 鸿蒙）：路径完全不变，`LaunchedEffect` 里 `isDesktopPlatform` 直接 return。
- 工具页（图谱 / 体检 / 3D）作为 `DesktopTool` 覆盖内容区，返回后恢复三栏，不压栈。

### 3.3 状态

```
DesktopWorkspace
├─ section: DesktopSectionView            // Notes / Wiki / Settings
├─ selectedNoteId / selectedPage / selectedTopic
├─ tagFilter / search                     // 列表筛选，跨 section 保留
├─ composerKey + draft: NoteDraft?        // 新建与「拖入 .md」共用
├─ sidebarOpen / inspectorOpen
├─ initialScreen（默认 Screen.Notes；PLUME_START 走查入口）
└─ tool: DesktopTool?                     // Graph / Lint / Orbit(topicId)
```

草稿通道复用外壳的 `DraftRequests`（replay = 1）：`DesktopWorkspace` 先订阅，移动端
`App` 的订阅在 `isDesktopPlatform` 时直接 return，避免两个消费者抢同一条草稿。

### 3.4 与外壳的边界

| 关注点 | 归属 |
| --- | --- |
| 窗口几何 / 托盘 / 单实例 / 文件关联 | `desktopMain/shell/`（见 windows-desktop-shell.md） |
| 自绘顶栏的菜单定义（`buildChromeMenus`）与快捷键兜底 | `desktopMain/main.kt` |
| 自绘顶栏的绘制与窗口拖动 / 按钮 | `desktopMain/ui/PlumeTitleBar.kt` |
| 三栏布局与面板状态 | `commonMain/ui/desktop/` |
| 数据读写 | `NoteRepository` / `WikiRepository`（与移动端同一套） |

## 4. 数据流

```
点击列表行 ──▶ selectedNoteId/selectedPage ──▶ DesktopNotesDetail / DesktopWikiPagePane
                                              └─ repository.get(...)（桌面实现带缓存）

侧栏标签 ──▶ tagFilter ──▶ DesktopListPane 过滤 ──▶ 只影响列表，不改选中项
侧栏知识网络 ──▶ selectedTopic ──▶ 文档列表过滤 ──▶ 图谱/3D 入口带上 topicId

Ctrl+N / 菜单「新建笔记」 ──▶ AppCommand.NewNote ──▶ App 忽略（桌面）→
     工作区 composerKey++、draft=null、selectedNoteId=null ──▶ 空白编辑器

拖入 .md ──▶ 外壳解析 ──▶ DraftRequests.emit ──▶ 工作区 section=Notes、draft=草稿、composerKey++
```

## 5. 边界与已知取舍

- **多窗口已实现（2026-12-15 起）**：`Ctrl+Shift+N` 或「文件 → 新窗口」；每窗口一条命令总线与自己的自绘顶栏。
- **无纸面浮卡**：`PaperSheet` 与 `sheetInset` 已删除；三块台面平铺相接，1dp 发丝线即唯一分隔，没有投影与圆角纸缝；`Radius.card = 16dp` 现在只用于弹窗 / 卡片类内容。
- **分栏宽度可拖拽**：区间 `180–320 / 280–560 / 220–420`，`clamped()` 兜住越界与 `NaN`；只在 `onDragEnd` 写一次 prefs，避免拖动过程频繁 `flush`。
- **响应式收缩**：窗口变窄时 `BoxWithConstraints` 先压信息栏（不低于 240dp），再压列表栏（不低于 280dp），保证正文 ≥ 440dp；三栏宽度偏好本身不改写。
- **页签条**：只在笔记/百科两区显示（设置页整页铺稿纸，不显示）；无打开的页签时不占高度；`×` 只在激活或悬停出现且位置固定，避免一排关闭键把页签挤满、悬停时左右抖动。激活态下划线必须用 `Modifier.drawBehind { drawRect(..., top = size.height - 2.dp) }` 画在页签自身底部（用子 `Box` + `align(BottomCenter)` 的写法在 40dp Row 里不会渲染出来）。
- **Markdown 表格**：列宽按内容估算（半角≈6dp，CJK 记 2 单位，上限 34 半角），窄栏横向滚动并右侧渐隐；不再按 `weight` 硬挤（会出现每行 3–4 个字）。
- **主题**：`PlumeTheme` 内包一层 `Surface` 提供 `LocalContentColor`，深色主题下未显式写 `color` 的文字不会变黑。
- **标签不持久化**：重启回到「自动选中最新一篇」；标签上限未设，超过一屏可横向滚动。
- **折叠侧栏不持久化**：重启回到展开态（避免用户误折叠后找不到导航）。
- **信息栏默认关闭**：首次进入优先把宽度给详情；`Ctrl+I` 或 ⓘ 打开。
- **两套 UI 并存**：`isDesktopPlatform` 是唯一开关；不要在两个分支里复制业务逻辑，数据与命令必须共用。
- **视觉语言（v5）**：桌面 = **一套暖色**：侧栏 / 自绘顶栏 = 画布 `background`（浅 `#EFEAE1`；深色侧栏 `#141311`、深色顶栏 `#171614`）→ 暖沙索引纸 → 暖白稿纸，三块平铺相接，靠色温差与 1dp 发丝线分层；靛蓝只留给主按钮、链接、选中指示与品牌标。浅色下侧栏与顶栏都由 `SideRail` / `ChromePalette` 读 `MaterialTheme` 令牌（深色主题下仍是暗色阶）；移动端用同一套暖纸令牌 + 品牌渐变头图。
- **自绘窗口壳的取舍**：去掉系统标题栏后，移窗（`chromeDrag`）、双击最大化、窗口钮、下拉菜单、`Ctrl+Q` / `Ctrl+Shift+D` 都由应用接管；系统右键菜单（还原/移动/大小/关闭）、Aero Snap / Win+方向键、任务栏跳转列表与缩略图按钮不再可用；最大化时起拖会先还原为浮动再跟随鼠标。`PlumeTitleBar` 最外层必须先 `Box(height(40.dp))` 再包 `PlumeTheme`，否则 `PlumeTheme` 内 `fillMaxSize` 的 Surface 会吃掉整个窗口高度。
- **绘图注意**：`DesktopIconButton` 的 `modifier` 参数用于在列表头 / 详情右上角定位；
  覆盖层与内容要按「后绘制在上」的顺序摆放。

## 6. 验证

| 项 | 结果 |
| --- | --- |
| `:composeApp:compileKotlinDesktop`（2026-12-16 v4 后复验） / `:composeApp:compileAndroidMain` | BUILD SUCCESSFUL |
| `:composeApp:desktopTest` | 31 个测试类，**216 tests / 0 failures**（2026-12-16 新增 `NavigatorTest` 3 例） |
| `:composeApp:createDistributable -x downloadWix` | BUILD SUCCESSFUL（产物 `composeApp/build/compose/binaries/main/app/Plume/Plume.exe`；本机 WiX 下载失败，需 `-x downloadWix` 跳过，安装包未生成；2026-12-16 改版后已重新打包） |
| 四屏验收（1440×900，打包产物，2026-12-17 v5 重拍） | 用 `PLUME_START=notes/wiki/page/settings` 启动打包应用、`PrintWindow(flags=2)` 抓帧：浅色暖沙顶栏、暖沙侧栏、暖沙列表、暖白稿纸、白卡选中 + 左靛蓝条、激活页签 2dp 主色下划线、沙色标签胶囊、设置整页稿纸 + 两枚分段均正常；左 / 顶栏与画布同色，无深色墨栏；截图 `docs/screenshots/desktop-workspace-notes.png`、`desktop-workspace-wiki.png`、`desktop-workspace-wiki-page.png`、`desktop-workspace-settings.png`、深色 `desktop-workspace-dark.png` |
| 真实点击走查（2026-12-17 v5，解锁桌面） | 打包浅色设置页点「深色」→ 深色设置（与 v4 相同的暗色阶：侧栏 `#141311`、顶栏 `#171614`）；点「笔记」→ 深色空态；点第一条笔记 → 深色编辑器截图（`f-notes-dark2`）；点「设置 → 浅色 → 笔记」→ 浅色笔记页，侧栏 / 顶栏与画布同为暖沙 `#EFEAE1`。浅 / 深色换肤、统一色后的侧栏层级、白卡选中、主按钮、页签下划线、状态栏均正常 |
| 移窗实测（2026-12-17） | 修复 `chromeDrag` 抖动后（绝对指针锚点，不再累加 `dragAmount`），用 Win32 鼠标事件合成拖动：水平 200px（20 步）窗口左缘 100→110→…→290 每步 +10px、单调无回退；反向斜拖（-150,+60）15 步线性；双击顶栏最大化 2560×1440、再双击还原 1360×840；还原后继续拖动仍 1:1。`:composeApp:compileKotlinDesktop` 与 `:composeApp:createDistributable -x downloadWix` BUILD SUCCESSFUL |
| 未做交互验证 | 自绘顶栏的下拉菜单、窗口三钮、边缘缩放；分栏手柄悬停 / 拖拽；`Ctrl+I` 信息栏打开态与多页签截图；悬停 / 按压缩放 / 转场手感——沿用旧结论与单测，需在桌面前手动补看（拖拽移窗与双击最大化已于 2026-12-17 实测） |
| 历史截图（v1，2026-12-05） | `desktop-workspace-inspector.png`、`desktop-workspace-resize.png`、`desktop-workspace-tabs.png` 为旧视觉存档，不代表 v2；v2 的信息栏打开态 / 拖拽 / 多页签未重拍 |
| 2026-12-08 配色改版 | 见 [ui-design-system.md](ui-design-system.md)，本轮 v2 沿用该色板并统一到 `MaterialTheme` 令牌 |

## 7. 后续

1. 补交互级走查：自绘顶栏菜单展开 / 窗口三钮、四边缩放命中区、分栏拖拽、信息栏打开态与多页签截图（拖拽移窗与双击最大化 2026-12-17 已实测）。
2. 补安装包打包（本机 `downloadWix` 访问 github 失败，`build/wix311` 目前只是占位；`createDistributable -x downloadWix` 可出 app-image）。
3. 列表虚拟化在万级笔记下的表现（当前 `LazyColumn` 已够用，待压测）。

## 2026-12-18 v6 变更

- 侧栏顶部：删除品牌行（logo + 羽记 + 副标题 + 折叠键）；改为整行「＋ 新建笔记」主按钮（`SidebarNewNoteButton`，靛蓝实心、与列表头「新建」同一动作），折叠键并排放在按钮右侧。顶栏左侧 logo 保留为纯图标（可拖拽移动窗口）。（v7 把靛蓝实心块改为白纸卡，见下）

## 2026-12-22 v7 变更

- 侧栏「新建笔记」去掉靛蓝实心块，改为**白纸卡**：`scheme.surface` 白底 + `Border.hairline` 发丝线 + `Radius.sm` 圆角、36dp 高、横 10/8dp 内距；内容 = `AppIcon(Plus, 14dp, tint = accent)` + 6dp + 13sp SemiBold `SideRail.text` 文案 + 弹性留白 + 右对齐 10.5sp `SideRail.dim` 的 `Ctrl N`。悬停 / 按下时描边转 `accent.copy(alpha = 0.45f)`，按下底色 `SideRail.hover`；不再使用饱和底色，与选中导航项（白卡 + 发丝线 + 主色短竖线）是同一材质语言。
- 自绘顶栏菜单扩充为 5 个：文件 / 编辑 / 视图 / 知识 / 帮助（VSCode 风格：高亮行、开关项左侧 ✓、右列快捷键、危险项红字）。详见 windows-desktop.md。
- 侧栏底部新增「资料库」入口（`DesktopTool.Sources`，Ctrl+3）→ 整屏 `DesktopSourcesScreen`（PDF 预览 / TXT 编辑 / 导入），见 sources-library.md。
- 「引用图谱」页顶部改为 3D 知识网络小图 + 节点信息面板 + 全屏按钮，见 citation-graph-3d.md。
- 全部界面文案接入 `I18n.t`，设置页新增「界面语言（跟随系统 / 中文 / English）」，见 i18n-language.md。
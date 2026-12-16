# 桌面三栏工作区（Windows / macOS / Linux）

> 状态：✅ 已实现（`desktopTest` 31 个测试类 / 216 tests / 0 failures）。2026-12-15 起桌面采用 **v2 纸面工作台**视觉语言；2026-12-16 随全应用「品牌配色对齐 + 动效 / 交互规范」（见 [ui-polish.md](ui-polish.md)）调整了浅/深色阶、百科详情 `Crossfade`、设置新增「减少动态效果」分段，并重拍四屏（笔记 / 百科空态 / 百科正文 / 设置）1440×900 静态截图；桌面被锁屏，未做交互级走查（详见 §6）。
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
| 左导航 228dp | 侧栏直接画在画布上（无纸面、无分隔线）。品牌区 52dp：品牌小标（靛蓝渐变块 + 纸飞机，28dp）+ 羽记 + 微型大写副标「PLUME · 本地知识库」+ 折叠按钮；导航三项（笔记带计数 / 百科 / 设置），选中为**白色胶囊 + 主色文字**（不再画左侧指示条）；微型字距分组标签「标签」「知识网络」（标签区与网络区共用一段可滚动区）；底部发丝线 + 引用图谱、结构体检、3D 知识网络。**没有「新建笔记」分组**，条目悬停 5% 墨色浅底 |
| 中列表 344dp | 一张浮起的纸。56dp 栏头：15sp 半粗标题 + 圆角计数徽标 `DesktopCount` + 信息栏开关（ⓘ）+「+ 新建」（仅笔记）；36dp 搜索框（`surfaceContainer` 浅底，聚焦回纸白 + 主色描边 + 3dp 光环）；筛选条件收成一枚主色浅底小标签 + 「清除」；笔记行（13sp 标题 / 相对时间 / 两行摘要 / 最多 3 个 `TagPill`）、文档行（26dp 类型色块 / 标题 / 一句话描述）；选中 = 10% 主色浅底圆角块，行不画涟漪 |
| 右详情 自适应 | 另一张纸，顶上是 38dp 页签条（纸面内的一排小书签）。笔记：工具栏 56dp（`DesktopSegmented` 编辑/预览、删除、保存）+ 阅读列（限宽 720dp、左右 44dp）+ 30dp 状态栏（主色小圆点 + 已保存 / 字数·`Ctrl+S`）；文档：56dp 头（Kind 徽标 + 缩略路径 + 分享）、720dp 阅读列（正文 `bodyLarge`）、引用来源（页码 `p.26` 单行不折行，行可点击跳转）、被引用；未选中时显示 380dp 空态（圆底图标 + 标题 + 一行说明 + 浅底快捷键提示胶囊） |
| 信息栏 272dp | 第三张纸。56dp 标题「信息」+ 关闭；笔记：三列统计（19sp 数字：字符 / 标签 / 段落）+ 发丝键值行（更新时间、标识）+ 标签胶囊；文档：三列统计（文档 / 引用边 / 网络）+ 当前文档标题/路径/Kind + 引用与被引用条数；设置页不显示 |
| 设置页 | 一张居中的 800dp 纸（不参与三栏挤压）；内部 760dp 列：30sp 标题「设置」+ 一行小字副标 + 5 个行式设置项 + 发丝线（主题分段、减少动态效果分段、数据位置、文件关联、关于）；值用浅底 mono 小胶囊；本页不显示页签条 |
| 首次进入 | 自动选中最新一篇笔记，避免右栏空白像「没加载完」 |
| 折叠侧栏 | 侧栏收起后列表头出现「展开」按钮；折叠状态只在本次会话内保留 |
| 分栏宽度 | 纸与纸之间的 10dp 纸缝就是命中区（`handleWidth = 9dp`）：静止时完全透明，悬停/拖动才在缝中央浮出 3×56dp 主色圆角竖条；拖动即改宽，松手立刻记入 `pane.sidebar/list/inspector`，重启恢复（默认 228 / 344 / 272dp）；窗口变窄时按「先压信息栏、再压列表」收缩，保证正文至少 440dp |
| 多窗口 | `Ctrl+Shift+N`（或「文件 → 新窗口」）再开一个窗口，两个窗口共享同一份数据、各自的标签条；原生菜单栏只在主窗口 |
| 多标签页 | 详情纸内顶部一条 38dp 页签：打开过的笔记/文档各占一格，激活为 `surfaceContainerHigh` 8dp 圆角小书签（12sp 半粗）+ 下沿发丝线、`×` 只在悬停或激活时出现（固定占 22dp 防抖动），`Ctrl+W` 关闭；关闭当前项回落到最后一个；保存草稿后标签原位换成笔记标题 |

快捷键沿用外壳层：`Ctrl+N` 新建、`Ctrl+S` 保存、`Ctrl+F` 搜索、`Ctrl+W` 关闭标签、`Ctrl+1/2` 切换笔记/百科、`Ctrl+Shift+N` 新窗口、
`Ctrl+I` 开关信息栏、`Alt+←` / `Esc` 返回、`Ctrl+Shift+D` 打开数据目录、`Ctrl+Q` 退出。

## 3. 代码设计

### 3.1 文件

| 文件 | 作用 |
| --- | --- |
| `composeApp/src/commonMain/kotlin/com/asd/plume/ui/desktop/DesktopWorkspace.kt` | 三栏骨架（`BoxWithConstraints` 响应式宽度）、状态（section/选中项/草稿/工具页）、画布 + `PaperSheet` 纸面布局、`ResizeHandle`（纸缝手柄）、`DesktopSidebar`、`DesktopTabStrip` / `DesktopTabItem`；新增 `initialScreen: Screen = Screen.Notes` 供 `PLUME_START` 指定初始屏 |
| `…/ui/desktop/DesktopWorkspacePanes.kt` | `DesktopSectionView`、`DesktopListPane`（栏头 + `DesktopCount` + 搜索 + 主色浅底筛选标签 + `NoteRow` / `PageRow`）、`DesktopNotesDetail`、`DesktopInspector`（三列统计 + 发丝键值行）、`DesktopSettingsPane`（760dp 列 + 浅底 mono 值胶囊）、`DesktopEmptyDetail` |
| `…/ui/desktop/DesktopNoteEditor.kt` | `DesktopNoteEditorPane` 与工具栏 / 正文 / 状态栏、`DesktopSegmented`、`DesktopConfirmDialog` |
| `…/ui/desktop/DesktopWikiPane.kt` | `DesktopWikiPagePane(..., onOpenPage)`：限宽正文、引用/被引用行可点击跳转 |
| `…/ui/desktop/DesktopKit.kt` | 桌面「纸与墨」层：`PaperSheet`、`DesktopRow`、`DesktopSectionLabel`、`DesktopCount`、`DesktopIconButton`、`DesktopPrimaryButton`（8dp 圆角小方钮）、`DesktopSearchField`（36dp 浅底）、`ReadingColumn`（720/44）、`DesktopStat`、`DesktopKeyValue` |
| `…/ui/wiki/MarkdownBody.kt` | 共用 Markdown 渲染：正文样式可注入（桌面传 bodyLarge）、表格按内容估宽 + 横向滚动 + 右侧渐隐 |
| `composeApp/src/desktopMain/kotlin/com/asd/plume/main.kt` | 菜单栏（视图 → 信息栏）、`onKeyEvent` 兜底（含 `Ctrl+I`）；`desktopStartScreen()` 读 `PLUME_START`（`wiki` / `graph` / `lint` / `settings` / `page`，`page` 可配 `PLUME_PAGE`） |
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
| 菜单栏与快捷键的菜单项 | `desktopMain/main.kt` |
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

- **不做多窗口**：一个窗口承载三栏；分屏请用系统贴靠。
- **纸面留白**：`DesktopMetrics.sheetInset = 10dp` 同时是窗口四边留白与纸缝宽度；纸面圆角 `Radius.card = 18dp`，浅色主题 14dp 靛蓝柔影 + `#E4E9F4` 发丝边，深色主题只用描边分层。
- **分栏宽度可拖拽**：区间 `180–320 / 280–560 / 220–420`，`clamped()` 兜住越界与 `NaN`；只在 `onDragEnd` 写一次 prefs，避免拖动过程频繁 `flush`。
- **响应式收缩**：窗口变窄时 `BoxWithConstraints` 先压信息栏（不低于 240dp），再压列表栏（不低于 280dp），保证正文 ≥ 440dp；三栏宽度偏好本身不改写。
- **页签条**：只在笔记/百科两区显示（设置页独立成纸，不显示）；无打开的页签时不占高度；`×` 只在激活或悬停出现且位置固定，避免一排关闭键把页签挤满、悬停时左右抖动。
- **Markdown 表格**：列宽按内容估算（半角≈6dp，CJK 记 2 单位，上限 34 半角），窄栏横向滚动并右侧渐隐；不再按 `weight` 硬挤（会出现每行 3–4 个字）。
- **主题**：`PlumeTheme` 内包一层 `Surface` 提供 `LocalContentColor`，深色主题下未显式写 `color` 的文字不会变黑。
- **标签不持久化**：重启回到「自动选中最新一篇」；标签上限未设，超过一屏可横向滚动。
- **折叠侧栏不持久化**：重启回到展开态（避免用户误折叠后找不到导航）。
- **信息栏默认关闭**：首次进入优先把宽度给详情；`Ctrl+I` 或 ⓘ 打开。
- **两套 UI 并存**：`isDesktopPlatform` 是唯一开关；不要在两个分支里复制业务逻辑，数据与命令必须共用。
- **视觉语言**：桌面 = 画布上的纸面、墨色的字、一线靛蓝；不再用整屏竖线分隔，也不在深色/浅色下各自维护几何——只换 MaterialTheme 令牌。移动端保持原有品牌渐变头图语言。
- **绘图注意**：`DesktopIconButton` 的 `modifier` 参数用于在列表头 / 详情右上角定位；
  覆盖层与内容要按「后绘制在上」的顺序摆放。

## 6. 验证

| 项 | 结果 |
| --- | --- |
| `:composeApp:compileKotlinDesktop`（2026-12-15 v2；2026-12-16 动效/配色改版后复验） | BUILD SUCCESSFUL |
| `:composeApp:desktopTest` | 31 个测试类，**216 tests / 0 failures**（2026-12-16 新增 `NavigatorTest` 3 例） |
| `:composeApp:createDistributable -x downloadWix` | BUILD SUCCESSFUL（产物 `composeApp/build/compose/binaries/main/app/Plume/Plume.exe`；本机 WiX 下载失败，需 `-x downloadWix` 跳过，安装包未生成；2026-12-16 改版后已重新打包） |
| 四屏静态验收（1440×900，打包产物） | 用 `PLUME_START=notes/wiki/page/settings` 启动打包应用、`PrintWindow(flags=2)` 抓帧：纸面三栏、选中胶囊、页签小书签、空态 hint 胶囊、设置 800dp 纸、设置页「减少动态效果」分段与新浅蓝色阶均正常；截图 `docs/screenshots/desktop-workspace-notes.png`、`desktop-workspace-wiki.png`、`desktop-workspace-wiki-page.png`、`desktop-workspace-settings.png`（2026-12-16 已重拍） |
| 交互级走查（悬停 / 纸缝拖拽 / 多页签 / 深色 / 信息栏打开态 / 动效手感） | ⏸ **本轮未做**：打包时桌面被锁屏（LogonUI），模拟鼠标/键盘无法送达，只能静态截图；这些路径沿用 2026-12-05 的实机结论与 2026-12-15 的单测，2026-12-16 改版新增的转场 / 按压缩放 / 主题分段 / 减少动态效果需解锁后补走查 |
| 历史截图（v1，2026-12-05） | `desktop-workspace-inspector.png`、`desktop-workspace-resize.png`、`desktop-workspace-tabs.png` 为旧视觉存档，不代表 v2；v2 的信息栏打开态 / 拖拽 / 多页签未重拍 |
| 2026-12-08 配色改版 | 见 [ui-design-system.md](ui-design-system.md)，本轮 v2 沿用该色板并统一到 `MaterialTheme` 令牌 |

## 7. 后续

1. 解锁后补交互级实机走查（悬停、纸缝拖拽、多页签、信息栏打开态、深色主题）并按 v2 重拍这几张截图。
2. 补安装包打包（本机 `downloadWix` 访问 github 失败，`build/wix311` 目前只是占位；`createDistributable -x downloadWix` 可出 app-image）。
3. 列表虚拟化在万级笔记下的表现（当前 `LazyColumn` 已够用，待压测）。

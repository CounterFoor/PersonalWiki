# 桌面三栏工作区（Windows / macOS / Linux）

> 状态：✅ 已实现（`desktopTest` 213 tests / 0 failures），Windows 实机走查通过（含分栏拖拽、宽度记忆、深色主题与 1264×861 窄窗响应式）。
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
| 左导航 228dp | 品牌行（品牌小标：靛蓝渐变块 + 纸飞机；羽记 + 折叠按钮）；导航三项（笔记带条数 / 百科 / 设置）；标签列表（`#tag` + 条数，点击即筛笔记）；知识网络列表（全部网络 + 各网络，点击即筛文档）；底部工具：引用图谱、结构体检、3D 知识网络。**不再有「新建笔记」分组**（新建只留在列表头），条目统一「悬停浅底 + 选中左侧 3dp 指示条」，底部工具区与上方分组拉开留白 |
| 中列表 344dp | 56dp 列表头：标题 + 弱化条数 + 信息栏开关（ⓘ）+「+ 新建」（仅笔记）；40dp 细描边搜索框（聚焦时主色描边 + 3dp 光环）；筛选条件可一键清除；笔记行（标题 / 相对时间 / 首行摘要 / 最多 3 个标签）、文档行（24dp Kind 色块 / 标题 / 一句话描述），整行悬停浅底 |
| 右详情 自适应 | 笔记：工具栏 56dp（编辑 / 预览分段、状态、删除、保存）+ 阅读限宽 736dp 编辑区（最小高 320dp）+ 30dp 状态栏；文档：56dp 头（Kind 徽标 + 缩略路径 + 分享）、限宽 736dp 正文、引用来源（页码 `p.26` 不折行，行可点击跳转）、被引用；未选中时显示引导性空态 |
| 信息栏 272dp | 笔记：三列统计（字符 / 标签 / 段落）+ 更新时间、标签、标识；文档：三列统计（文档 / 引用边 / 网络）+ 当前文档标题/路径/Kind + 引用与被引用条数；设置页不显示 |
| 设置页 | 标题 + 副标题与 4 个行式设置项统一在 760dp 列内左对齐（主题分段、数据位置、文件关联、关于）；本页不显示标签条 |
| 首次进入 | 自动选中最新一篇笔记，避免右栏空白像「没加载完」 |
| 折叠侧栏 | 侧栏收起后列表头出现「展开」按钮；折叠状态只在本次会话内保留 |
| 分栏宽度 | 三处 1dp 分隔线是 7dp 命中区，悬停变主色；拖动即改宽，松手立刻记入 `pane.sidebar/list/inspector`，重启恢复（默认 228 / 344 / 272dp）；窗口变窄时按「先压信息栏、再压列表」收缩，保证正文至少 440dp |
| 多窗口 | `Ctrl+Shift+N`（或「文件 → 新窗口」）再开一个窗口，两个窗口共享同一份数据、各自的标签条；原生菜单栏只在主窗口 |
| 多标签页 | 详情区顶部一条 40dp 页签：打开过的笔记/文档各占一格，激活为白底 + 顶部 2dp 主色线、`×` 只在悬停或激活时出现，`Ctrl+W` 关闭；关闭当前项回落到最后一个；保存草稿后标签原位换成笔记标题 |

快捷键沿用外壳层：`Ctrl+N` 新建、`Ctrl+S` 保存、`Ctrl+F` 搜索、`Ctrl+W` 关闭标签、`Ctrl+1/2` 切换笔记/百科、`Ctrl+Shift+N` 新窗口、
`Ctrl+I` 开关信息栏、`Alt+←` / `Esc` 返回、`Ctrl+Shift+D` 打开数据目录、`Ctrl+Q` 退出。

## 3. 代码设计

### 3.1 文件

| 文件 | 作用 |
| --- | --- |
| `composeApp/src/commonMain/kotlin/com/asd/plume/ui/desktop/DesktopWorkspace.kt` | 三栏骨架（`BoxWithConstraints` 响应式宽度）、状态（section/选中项/草稿/工具页）、`DesktopSidebar`、`DesktopTabStrip` / `DesktopTabItem` |
| `…/ui/desktop/DesktopWorkspacePanes.kt` | `DesktopSectionView`、`DesktopListPane`（含 `NoteRow` / `PageRow`）、`DesktopNotesDetail`、`DesktopInspector`（三列统计 + 键值行）、`DesktopSettingsPane`、`DesktopEmptyDetail` |
| `…/ui/desktop/DesktopNoteEditor.kt` | `DesktopNoteEditorPane` 与工具栏 / 正文 / 状态栏、`DesktopSegmented`、`DesktopConfirmDialog` |
| `…/ui/desktop/DesktopWikiPane.kt` | `DesktopWikiPagePane(..., onOpenPage)`：限宽正文、引用/被引用行可点击跳转 |
| `…/ui/desktop/DesktopKit.kt` | 桌面密度组件：`DesktopRow`、`DesktopSectionLabel`、`DesktopIconButton`、`DesktopPrimaryButton`、`DesktopSearchField`、`ReadingColumn`、`DesktopStat`、`DesktopKeyValue` |
| `…/ui/wiki/MarkdownBody.kt` | 共用 Markdown 渲染：正文样式可注入（桌面传 bodyLarge）、表格按内容估宽 + 横向滚动 + 右侧渐隐 |
| `composeApp/src/desktopMain/kotlin/com/asd/plume/main.kt` | 菜单栏（视图 → 信息栏）、`onKeyEvent` 兜底（含 `Ctrl+I`） |
| `…/navigation/AppCommand.kt` | 新增 `AppCommand.ToggleInspector` |

### 3.2 为什么绕过 Navigator

手机端是栈式导航（`Screen` + `Navigator` + `BackDispatcher`），一次只呈现一件事；
桌面端三栏是**并列状态**（选中项、筛选、工具页），如果硬塞进 Navigator，会出现
「返回上一页」与「取消选中」两套语义打架的问题。因此：

```kotlin
if (isDesktopPlatform) {
    DesktopWorkspace(container = container)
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
- **分栏宽度可拖拽**：区间 `180–320 / 280–560 / 220–420`，`clamped()` 兜住越界与 `NaN`；只在 `onDragEnd` 写一次 prefs，避免拖动过程频繁 `flush`。
- **响应式收缩**：窗口变窄时 `BoxWithConstraints` 先压信息栏（不低于 240dp），再压列表栏（不低于 280dp），保证正文 ≥ 440dp；三栏宽度偏好本身不改写。
- **标签条**：只在笔记/百科两区显示，设置页是全屏页不显示；`×` 悬停才出现，避免一排关闭键把页签挤满。
- **Markdown 表格**：列宽按内容估算（半角≈6dp，CJK 记 2 单位，上限 34 半角），窄栏横向滚动并右侧渐隐；不再按 `weight` 硬挤（会出现每行 3–4 个字）。
- **主题**：`PlumeTheme` 内包一层 `Surface` 提供 `LocalContentColor`，深色主题下未显式写 `color` 的文字不会变黑。
- **标签不持久化**：重启回到「自动选中最新一篇」；标签上限未设，超过一屏可横向滚动。
- **折叠侧栏不持久化**：重启回到展开态（避免用户误折叠后找不到导航）。
- **信息栏默认关闭**：首次进入优先把宽度给详情；`Ctrl+I` 或 ⓘ 打开。
- **两套 UI 并存**：`isDesktopPlatform` 是唯一开关；不要在两个分支里复制业务逻辑，数据与命令必须共用。
- **绘图注意**：`DesktopIconButton` 的 `modifier` 参数用于在列表头 / 详情右上角定位；
  覆盖层与内容要按「后绘制在上」的顺序摆放。

## 6. 验证

| 项 | 结果 |
| --- | --- |
| `:composeApp:compileKotlinDesktop` | BUILD SUCCESSFUL（2026-12-05，18s） |
| `:composeApp:desktopTest` | 30 个测试类，**213 tests / 0 failures** |
| Windows 实机（1280×860、1264×861） | 三栏渲染正常；自动选中最新笔记；点 ⓘ / `Ctrl+I` 开关信息栏（窄窗自动压到 270dp）；点「百科」切列表与文档正文（表格横向滚动 + 右侧渐隐、引用页码单行、被引用可点击）；状态栏显示「已保存 / 61 字 · Ctrl+S 保存」；深色主题全文可读 |
| 截图 | `docs/screenshots/desktop-workspace-notes.png`、`desktop-workspace-wiki.png`、`desktop-workspace-wiki-page.png`、`desktop-workspace-inspector.png`、`desktop-workspace-resize.png`、`desktop-workspace-tabs.png`（2026-12-05 全部按新版重拍） |
| 多标签实机 | 打开两篇笔记各占一格、切回/关闭（`Ctrl+W`）正常；打开百科文档追加第三格且与笔记标签并存（截图 `desktop-workspace-tabs.png`） |
| 分栏拖拽实机 | 侧栏 +70 → `pane.sidebar=297`；列表 +70 → `pane.list=413`；信息栏 −60 → `pane.inspector=331`；重启后三者恢复（截图 `desktop-workspace-resize.png`） |
| 2026-12-08 配色改版 | 整套配色改为应用图标色板（见 [ui-design-system.md](ui-design-system.md)）：`compileKotlinDesktop` BUILD SUCCESSFUL、`desktopTest` 213 tests / 0 failures；**实机走查与截图未重拍**，上表 2026-12-05 的截图仍是旧配色 |

## 7. 后续

1. 多标签页（同一窗口切换多个笔记/文档）、多窗口（`Window` 多开 + 每窗独立导航）。
2. 列表虚拟化在万级笔记下的表现（当前 `LazyColumn` 已够用，待压测）。

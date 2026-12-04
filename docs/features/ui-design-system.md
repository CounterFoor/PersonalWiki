# 设计系统与界面重构

## 目标

把脚手架阶段的 Material 默认外观，升级成一套有品牌感、信息层级清晰的视觉语言：

- **跨端一致**：所有样式与组件都在 `commonMain`，Android / iOS / Desktop / HarmonyOS 共用同一份代码。
- **零图标依赖**：CMP 1.12.2 没有 `material-icons-extended`（坐标 404），图标全部用 `Canvas` 手绘，避免版本耦合。
- **有设计令牌**：颜色、字号、间距、圆角集中定义，屏幕里不再出现散落的魔法值。
- **动效克制**：只保留转场、选中态、按压态三处动画，时长 120–260ms。
- **桌面与移动共用一套词汇**：同一批组件在桌面上换成「56dp 工具栏 / 34dp 行高 / 悬停浅底 + 左侧指示条 / 阅读限宽 736dp」的密度，而不是另起一套控件。

## 用户可见行为

| 屏幕 | 改造后 |
| --- | --- |
| 笔记列表 | 渐变头图（标题 + 一句话定位 + 笔记/标签/有标签三个统计）、胶囊搜索框、左侧 3dp 主色条卡片、标签胶囊、时钟 + 相对时间、垃圾桶图标、空态插画、56dp 主色 FAB |
| 笔记编辑 | 图标返回 / 删除，主色胶囊「保存」（标题为空时禁用），无边框大标题 + 内容输入，底部圆角栏显示「已载入本地数据库 / 尚未保存」与字数统计 |
| 设置 | 品牌卡（图标 + 定位 + v0.1.0 徽章）、分组卡（外观 / 存储 / 关于）、三段式主题控件（跟随系统 / 浅色 / 深色，选中胶囊有颜色动画）、分隔线 + 技术栈胶囊 |
| 百科列表 | 青→蓝渐变头图（知识网络 + 页面/源文件/引用边统计 + 图谱/体检入口）、胶囊搜索、枢纽页卡、按类型分组的卡片（圆形图标底色随类型变化 + 右箭头）、引用网络摘要卡 |
| 页面详情 | 类型徽章头卡（底色随类型）、标题 / 描述 / 日期 / 路径、标签胶囊、Markdown 卡片、引用来源行（`[n]` 徽章 + 文件名 + 页码）、相关页面与被引用列表 |
| 引用图谱 | 弧线边（脚注引用更粗更深、跨页链接更细更淡）、节点大小随度数变化、页面节点白色描边与光晕、图例 + 统计徽章 + 阅读说明 |
| 体检 | 健康度头图（结构健康 / 需要修复 + 错误与提醒统计）、按严重度分组的卡片、左侧严重度色条、`ERROR` / `WARN` 徽章 |
| 全局 | 页面切换淡入 + 轻微右滑（退出 120ms 淡出），底部 Tab 选中态从图标变为「图标 + 文字」胶囊 |
| 桌面三栏 | 侧栏去掉重复的「新建」入口（只留列表头「+ 新建」）；导航/标签/网络条目统一成「悬停浅底 + 选中左侧指示条」的 `DesktopRow`；底部工具区单独留白不再贴窗口底 |
| 桌面列表 | 56dp 列表头：标题 + 弱化条数 + ⓘ + 「+ 新建」（仅笔记）；40dp 细描边搜索框；行悬停浅底、选中指示条；文档行图标块 26dp |
| 桌面详情 | 标签条 40dp（激活为白底页签，`×` 只在悬停/激活出现）；正文阅读限宽 736dp、左右留白 40dp；引用来源页码单行不折行、可点击跳转；Markdown 表格按内容估算列宽并横向滚动，窄栏右侧有渐隐提示 |
| 桌面信息栏 | 56dp 标题栏；概览用三列「数字 + 说明」统计（文档 / 引用边 / 网络、字符 / 标签 / 段落），下面接细线键值行（更新时间 / 标识 / 引用 / 被引用） |
| 桌面设置 | 标题与副标题、行式设置项统一在 760dp 列内左对齐；不显示笔记/文档标签条 |

## 代码设计

### 设计令牌

| 文件 | 内容 |
| --- | --- |
| `composeApp/src/commonMain/kotlin/com/asd/plume/ui/theme/Dimens.kt` | `Spacing`（xs 4 / sm 8 / md 12 / lg 16 / xl 24 / xxl 32 / listBottom 112 / screenHorizontal 16）、`Radius`（**xs 8** / sm 10 / md 14 / card 18 / hero 26）、`IconSize`（sm 16 / md 20 / lg 24 / hero 40）、`DesktopMetrics`（headerHeight 56 / tabStripHeight 40 / railPadding 12 / rowHeight 34 / **readingMaxWidth 736** / readingPadding 40 / iconButton 28） |
| `.../ui/theme/Theme.kt` | `LightColors` / `DarkColors`（主色 `#4457C7`、辅色青绿 `#2F7C77`、强调橙 `#B4611E`；surface 色阶整体收敛、文字用 `#1B1D26` / `#E7E9F2`，含 `surfaceContainerLow/Normal/High/Highest` 与 `outlineVariant`）、`AppTypography`（displaySmall 32sp Bold … labelSmall 11sp；**补 headlineLarge 30sp、bodyLarge 15/24、bodyMedium 14/22、bodySmall 12/19**）、`AppShapes`(6/8/10/14/18/26dp)、`PlumeTheme(darkTheme, content)`——**内部包一层 `Surface(background/onBackground)` 提供 `LocalContentColor`**，否则深色下未显式写 `color` 的文字会落回黑色 |
| `.../ui/components/AppIcons.kt` | `enum class AppIconKind { Notes, Wiki, Settings, Search, Plus, Graph, Lint, Back, Forward, Tag, Trash, Close, Sparkle, Source, Clock, Share, Info }` + `AppIcon(kind, modifier, size, tint)`；全部用 `Canvas` + `Stroke` 绘制，线宽按 `minDimension * 0.085f` 自适应 |
| `.../ui/components/Common.kt` | `HeroHeader`（渐变收敛到 primary→lerp(tertiary, 0.3)）、`StatPill`、`PillSearchField`、`TagPill`、`AppBadge`、`SectionHeader`、`EmptyState(icon, title, message, hint)`（52dp 圆底 / 22dp 图标 / titleSmall）、`IconAction`、`RoundIconAction`、`InfoRow`、`Hairline`、`MetricText` |
| `.../ui/components/AppBottomBar.kt` | `AppBottomBar(selected, onSelect)`；`BottomBarItem` 用 `animateColorAsState` 把选中项背景渐变到 `primaryContainer`，选中时展开文字 |
| `.../ui/desktop/DesktopKit.kt` | 桌面专用桌面密度组件：`DesktopRow`（悬停 4.5% 浅底 + 选中 10% 底 + 左侧 3dp 指示条）、`DesktopSectionLabel`、`DesktopIconButton`（28dp）、`DesktopPrimaryButton`、`DesktopSearchField`（40dp 细描边）、`ReadingColumn`（限宽 736 + 左右 40dp）、`DesktopStat`、`DesktopKeyValue` |

### 屏幕文件

| 文件 | 关键实现 |
| --- | --- |
| `ui/notes/NotesListScreen.kt` | `HeroHeader` + `PillSearchField` + `SectionHeader`；`NoteCard` 用 `Row(Modifier.height(IntrinsicSize.Min))` 让左侧 3dp 色条 `fillMaxHeight()` 撑满；私有 `CreateNoteFab` 用 56dp `Surface(onClick)` |
| `ui/note/NoteEditorScreen.kt` | 两个 `BasicTextField`（标题 headlineMedium、正文 bodyLarge）+ `SaveButton`（胶囊，禁用态 `surfaceContainerHigh`）+ `EditorFooter` |
| `ui/settings/SettingsScreen.kt` | `BrandCard`、`SettingsGroup(title, icon)`、私有 `ThemeSegmentedControl`（每段 `animateColorAsState`） |
| `ui/wiki/WikiListScreen.kt` | 私有 `WikiHero`（`Brush.linearGradient(secondary → primary 0.65)`，`IconAction(tint = onSecondary)`）、`HubCard`、`PageCard`、`SourcesSummaryCard` |
| `ui/wiki/WikiPageScreen.kt` | `PageHeadCard`（容器色按 `PageKind`）、`SectionTitle(icon, text, count)`、`LinkRow` |
| `ui/wiki/WikiGraphScreen.kt` | Canvas 320dp：页面内环、源文件外环，边用 `quadraticTo` 弯曲（Citation bend 0.14 / CrossRef 0.24），节点半径按度数 4.5–8dp，`GraphSummary` 提供图例 |
| `ui/wiki/WikiLintScreen.kt` | `HeroHeader` + `SectionHeader` + `FindingCard`（左侧 4dp 严重度色条 + 圆形图标底 + `AppBadge`） |
| `ui/wiki/MarkdownBody.kt` | `MarkdownBody(body, modifier, imageStore, bodyStyle)`；`MdTable` 按内容估算列宽（半角≈6dp、CJK 记 2 单位、上限 34 半角），容器横向滚动并在可继续滚动时右侧渐隐 |
| `ui/desktop/DesktopWorkspace.kt` | `BoxWithConstraints` 内做响应式分栏（窗口窄时先压信息栏、再压列表，正文至少 440dp）；`DesktopSidebar`（分组标签 + `DesktopRow` 条目 + 底部工具区）、`DesktopTabStrip` / `DesktopTabItem`（40dp 页签） |
| `ui/desktop/DesktopWorkspacePanes.kt` | `DesktopListPane`（56dp 头 + `DesktopSearchField` + `NoteRow`/`PageRow`）、`DesktopInspector`（三列统计 + 键值行）、`DesktopSettingsPane`（760dp 列，标题左对齐）、`DesktopEmptyDetail(icon, title, message, hint)` |
| `ui/desktop/DesktopNoteEditor.kt` | 工具栏 56dp + `DesktopSegmented`（浅槽白滑块）+ `ReadingColumn` 编辑区（最小高 320dp）+ 30dp 状态栏 |
| `ui/desktop/DesktopWikiPane.kt` | `DesktopWikiPagePane(..., onOpenPage)`：56dp 头（Kind + 缩略路径）、`ReadingColumn` 正文、引用来源页码 `maxLines = 1 / softWrap = false`、被引用行可点击跳转 |
| `App.kt` | 用 `AnimatedContent(targetState = navigator.current, ...)` 包住 `when (screen)`；新增可选参数 `startScreen: Screen = Screen.Notes` |
| `composeApp/src/desktopMain/kotlin/com/asd/plume/main.kt` | 读环境变量 `PERSONALWIKI_START`（`wiki` / `graph` / `lint` / `settings` / `page`）直接打开对应屏幕，用于截图与视觉走查 |

## 数据流

无新增状态：所有屏幕仍然只依赖 `AppContainer` 暴露的 `FLow`（`observeNotes` / `observePages` / `observeSources` / `observeGraph`）与 `AppSettings.themeMode`；
设计系统纯粹是「表现层映射」——颜色与排版由 `MaterialTheme` 提供给所有组件，主题切换时 `PlumeTheme` 重建 ColorScheme/Typography/Shapes，界面即时换肤。

## 边界与未实现

- **图标**：手绘线性图标集，只覆盖当前用到的 18 个语义；新增图标要在 `AppIconKind` 与 `Canvas` 绘制分支里同时加。
- **图谱**：固定圆环布局，不支持拖拽/缩放/力导向；节点多时（>40）会拥挤。
- **表格**：窄侧栏下表格按「内容估算列宽 + 横向滚动」呈现，右侧渐隐提示可滚，不做单元格换行压缩（避免每行只剩 3–4 个字）。
- **深色主题**：文字颜色依赖 `PlumeTheme` 提供的 `LocalContentColor`；新增自绘布局若包在 `MaterialTheme` 之外，需要自己指定 `color`。
- **加载态**：仓库是同步内存/本地查询，没有骨架屏；未来接远端同步时需要 `Shimmer` 组件。
- **无障碍**：图标按钮都有 `contentDescription`，但自定义 Canvas 图标没有语义描述细节；对比度按 M3 令牌取值，尚未做自动化对比度检测。
- **平台差异**：iOS 使用同一套 Compose 渲染；鸿蒙走 CPF-KMP-CMP fork，字体回退由系统决定（已验证渲染一致）。

## 验证方式

```bash
# 1) 单元测试 + Android 打包
./gradlew.bat :composeApp:desktopTest :androidApp:assembleDebug

# 2) 鸿蒙共享代码编译（验证 commonMain 没有 Java 专有 API）
cd harmony && ./gradlew.bat :shared:compileKotlinOhosArm64

# 3) 桌面截图（启动即打开指定屏幕）
PERSONALWIKI_START=wiki ./gradlew.bat :composeApp:run
```

- 2026-11-26：`desktopTest` 46 例绿，APK 12,126,215 B；`compileKotlinOhosArm64` BUILD SUCCESSFUL。
- 截图（`docs/screenshots/`）：`desktop-notes-list.png`、`desktop-note-editor.png`、`desktop-settings.png`、`desktop-wiki-list.png`、
  `desktop-wiki-page.png`、`desktop-wiki-graph.png`、`desktop-wiki-lint.png`。
- 2026-12-05：桌面三栏与共用组件按「简洁精美」重排（`DesktopRow` / `ReadingColumn` / 56dp 工具栏 / 40dp 页签 / 信息栏统计）；
  `:composeApp:compileKotlinDesktop` BUILD SUCCESSFUL，1280×860 与 1264×861 实机走查（浅色 + 深色）通过；
  同步更新 `docs/screenshots/desktop-workspace-*.png` 四张桌面截图。
- 踩坑记录：`commonMain` 不能引用 `java.lang.Math`（Kotlin/Native 无此类），数学函数统一用 `kotlin.math`；
  `PlumeTheme` 若只调 `MaterialTheme`，`LocalContentColor` 是黑色，深色主题会出现「深底黑字」。

# 设计系统与界面重构

## 目标

把脚手架阶段的 Material 默认外观，升级成一套有品牌感、信息层级清晰的视觉语言：

- **配色即图标**：整套色板取自应用图标（`docs/branding/app-icon.png`）——纸飞机三档蓝（深靛 `#2B309E` / 靛蓝 `#434CD6` / 长春花 `#7C89FF`）与底纸浅蓝（`#E9F0FF → #CEE0FF`）。界面里不再出现图标之外的色相；唯一的例外是体检「提醒」的琥珀，它是状态色而不是品牌色。
- **科技感来自克制**：靛蓝渐变 + 图标同款的斜向柔光带与速度虚线、1dp 描边代替阴影、聚焦光环、实心主色的选中态；深色主题是带靛味的深空蓝而不是中性灰，切换主题时层级连续。
- **跨端一致**：所有样式与组件都在 `commonMain`，Android / iOS / Desktop / HarmonyOS 共用同一份代码。
- **零图标依赖**：CMP 1.12.2 没有 `material-icons-extended`（坐标 404），图标全部用 `Canvas` 手绘，避免版本耦合。
- **有设计令牌**：颜色、字号、间距、圆角、描边集中定义，屏幕里不再出现散落的魔法值。
- **动效克制**：只保留转场、选中态、按压态三处动画；时长、缓动与按压缩放统一取自 `Motion` 令牌，规范见 [ui-polish.md](ui-polish.md)。
- **桌面与移动共用一套词汇**：同一批组件在桌面上换成「56dp 工具栏 / 34dp 行高 / 悬停浅底 + 左侧指示条 / 阅读限宽 736dp」的密度，而不是另起一套控件。
- **纸面工作台（2026-12-15，桌面 v2）**：桌面只留三样东西——画布上的纸面、墨色的字、一线靛蓝。侧栏直接画在画布 `background` 上，列表 / 详情 / 信息栏是浮起的白色 `PaperSheet`（14dp 靛蓝柔影 + 发丝描边，窗口四边与纸缝留 10dp）；原来贯穿全高的 1dp 竖分隔线改成「纸缝」命中区——静止时完全透明，悬停/拖动才在缝中浮出一枚 3×56dp 主色圆角竖条；交互原语（行、按钮、搜索框、页签、分段）统一 8–10dp 圆角 + 轻悬停。

## 用户可见行为

| 屏幕 | 改造后 |
| --- | --- |
| 笔记列表 | 靛蓝品牌头图（品牌小标 + `PLUME` + 标题 + 一句话定位 + 三个玻璃统计胶囊）、描边胶囊搜索框（聚焦时描边转主色）、白面描边卡片 + 左侧「靛蓝→长春花」渐变书签条、标签胶囊、时钟 + 相对时间、垃圾桶图标、空态圆环、56dp 渐变 FAB |
| 笔记编辑 | 图标返回 / 删除，主色胶囊「保存」（标题为空时禁用），无边框大标题 + 内容输入，底部圆角栏显示「已载入本地数据库 / 尚未保存」与字数统计 |
| 设置 | 品牌卡（与头图同一块靛蓝底板 + 白色纸飞机 + 羽记 + 定位）、描边分组卡（外观 / 账号 / 存储）、三段式主题控件（选中胶囊有颜色动画）、分隔线 |
| 百科列表 | 与笔记同一块品牌头图（顶部一行：百科 + 图谱 / 体检入口）、描边枢纽页卡、按类型分组的描边卡片（圆形图标底色按类型取品牌蓝四档 + 右箭头）、引用网络摘要卡 |
| 页面详情 | 类型徽章头卡（底色随类型 + 描边）、标题 / 描述 / 日期 / 路径、标签胶囊、Markdown 卡片、引用来源行（`[n]` 徽章 + 文件名 + 页码）、相关页面与被引用列表 |
| 引用图谱 | 弧线边（脚注引用更粗更深、跨页链接更细更淡）、节点大小随度数变化、页面节点主色靛蓝、源文件节点天蓝、图例 + 统计徽章 + 阅读说明 |
| 体检 | 健康度头图（结构健康 / 需要修复 + 错误与提醒统计）、按严重度分组的描边卡片、左侧严重度色条（错误红 / 提醒琥珀）、`ERROR` / `WARN` 徽章 |
| 3D 知识网络 | 深靛到近黑的径向底、立方体线框长春花、节点按类型取品牌蓝（概念长春花 / 实体天蓝 / 对比浅长春花 / 计划淡长春花 / 其他灰蓝）、引用边淡长春花、跨页链接长春花 |
| 全局 | 页面切换淡入 + 轻微右滑（退出 120ms 淡出），底部 Tab 选中态从图标变为「实心主色胶囊 + 图标 + 文字」 |
| 桌面三栏 | 画布 `background` + 纸面 `PaperSheet`：侧栏无纸无分隔线直接落在画布上 → 列表纸 → 详情纸 → 信息栏纸，纸缝 10dp；选中 = 白色 / 10% 主色浅底圆角块（不再用左侧 3dp 指示条）；悬停 = 5% 墨色浅底、按压 9%；行不画涟漪 |
| 桌面侧栏 | 品牌区 52dp（`BrandMark` 28dp + 羽记 + 微型大写副标「PLUME · 本地知识库」+ 折叠键）；导航三项（笔记带计数 / 百科 / 设置）；`DesktopSectionLabel` 微型字距标签（标签 / 知识网络共用一段可滚动区）；底部发丝线 + 三个工具入口；选中项为白色胶囊 + 主色文字 |
| 桌面列表 | 56dp 栏头：15sp 半粗标题 + 圆角计数徽标 `DesktopCount` + ⓘ + 「+ 新建」（仅笔记）；36dp 搜索框（`surfaceContainer` 浅底，聚焦回纸白 + 主色描边 + 3dp 光环）；筛选条件收成一枚主色浅底小标签 + 「清除」；笔记行 13sp 标题 / 10.5sp 相对时间 / 12sp 摘要两行 / 最多 3 个 `TagPill`；文档行 26dp 类型色块（7dp 圆角） |
| 桌面详情 | 页签条 38dp 是纸面内的一排「小书签」：激活 = `surfaceContainerHigh` 的 8dp 圆角小片（12sp 半粗）+ 下沿发丝线，关闭键只在激活或悬停出现；正文阅读列限宽 720dp、左右 44dp；笔记工具栏 56dp：`DesktopSegmented`（8dp 圆角浅槽 + 白色滑块）/ 删除 / 保存（8dp 圆角小方钮）；状态栏 30dp：主色小圆点 + 「已保存」/ 字数与 `Ctrl+S`；文档头 56dp：Kind 徽标 + 缩略路径 + 分享；Markdown 表格按内容估宽 + 横向滚动 + 右侧渐隐 |
| 桌面信息栏 | 56dp 标题「信息」+ 关闭；三列统计（19sp 半粗数字 + 10.5sp 说明）：文档 / 引用边 / 网络、字符 / 标签 / 段落；发丝分隔的键值行（更新时间 / 标识 / 引用 / 被引用）；当前文档标题 + 路径 + Kind 徽标；不显示在设置页 |
| 桌面设置 | 设置占一张居中的 800dp 纸（不参与三栏挤压），内部 760dp 列：标题 30sp + 副标「偏好、数据位置与版本信息。所有内容只保存在这台电脑上。」+ 行式设置项 + 发丝线，值用浅底 mono 小胶囊 |
| 桌面空态 | 380dp 居中：`EmptyState` 圆底图标 + 标题 + 一行说明 + `hint` 浅底小胶囊（如「Ctrl+F 搜索文档 · Ctrl+2 切到百科」） |

## 代码设计

### 设计令牌

| 文件 | 内容 |
| --- | --- |
| `composeApp/src/commonMain/kotlin/com/asd/plume/ui/theme/Motion.kt` | `Motion`（Fast 140 / Standard 220 / Emphasized 320；Ease / Decelerate / Accelerate；PressedScale 0.975）、`LocalReducedMotion`、`Modifier.pressScale`、`Modifier.pressableClick`；详见 [ui-polish.md](ui-polish.md) |
| `composeApp/src/commonMain/kotlin/com/asd/plume/ui/theme/Dimens.kt` | `Spacing`（xs 4 / sm 8 / md 12 / lg 16 / xl 24 / xxl 32 / listBottom 112 / screenHorizontal 16）、`Radius`（xs 8 / sm 10 / md 14 / card 18 / hero 26）、**`Border`（hairline 1 / accent 3）**、`IconSize`（sm 16 / md 20 / lg 24 / hero 40）、`DesktopMetrics`（headerHeight 56 / tabStripHeight 38 / railPadding 12 / rowHeight 34 / readingMaxWidth 720 / readingPadding 44 / iconButton 28 / sheetInset 10 / handleWidth 9） |
| `.../ui/theme/Theme.kt` | `Brand`（图标五色：IndigoDeep `#2B309E` / Indigo `#434CD6` / Periwinkle `#7C89FF` / PaperTop `#E9F0FF` / PaperBottom `#CEE0FF`，与 `.tools/make-icon.js` 的 `C` 一一对应）、`PlumePalette` + `LocalPlumePalette`（品牌五色固定；`warn` / `warnContainer` / `onWarnContainer` 随主题，浅 `#B4611E / #FFE6CF / #4A2400`、深 `#F3B27A / #5A3714 / #FFDCBF`）、`LightColors`（primary `#434CD6`、primaryContainer `#E1E6FF`、secondary `#5A64DD`、tertiary `#2563EB`、background `#F4F7FF`、surface `#FFFFFF`、surfaceVariant `#E9EEFF`、容器阶 `#F8FAFF / #F1F5FF / #E9F0FF / #DDE5FF`、outlineVariant `#D6DEF6`、文字 `#141829` / `#56607F`）、`DarkColors`（primary `#7C89FF`、primaryContainer `#2B309E`、background `#090C18`、surfaceVariant `#1B2140`、容器阶 `#0D1120 / #141930 / #1B2140 / #252C52`、文字 `#E6E9F8` / `#A9B2D3`）、`AppTypography`（displaySmall 32sp Bold … labelSmall 11sp；bodyLarge 15/24、bodyMedium 14/22、bodySmall 12/19）、`AppShapes`（6/8/10/14/18/26dp）、`PlumeTheme(darkTheme, reducedMotion, content)`——先 `CompositionLocalProvider(LocalPlumePalette, LocalReducedMotion)`，再 `MaterialTheme`，**内部包一层 `Surface(background/onBackground)` 提供 `LocalContentColor`**，否则深色下未显式写 `color` 的文字会落回黑色；`reducedMotion` 默认 `false`，见 [ui-polish.md](ui-polish.md) |
| `.../ui/components/AppIcons.kt` | `enum class AppIconKind { Notes, Wiki, Settings, Search, Plus, Graph, Lint, Back, Forward, Tag, Trash, Close, Sparkle, Source, Clock, Share, Account, Info, Plume }` + `AppIcon(kind, modifier, size, tint)`；全部用 `Canvas` + `Stroke` 绘制，线宽按 `minDimension * 0.085f` 自适应；`Plume` 是与图标同向的纸飞机线稿 |
| `.../ui/components/Common.kt` | `BrandSurface`（靛蓝渐变 + `drawHeroMotif`：右上柔光、两道斜向柔光带、右下三道速度虚线）、`HeroHeader(title, subtitle, stats, header)`、`BrandMark`（渐变圆角块 + 纸飞机）、`StatPill`（玻璃胶囊：半透明底 + 细描边）、**`AppCard`（白面 + 1dp 描边）**、`PillSearchField`（描边，聚焦转主色）、`TagPill`、`AppBadge`、`SectionHeader`（左侧 3dp 主色短竖条 + 计数胶囊）、`EmptyState(icon, title, message, modifier, hint)`（圆底 + 细环 + 可选浅底提示胶囊）、`IconAction`、`RoundIconAction`、`InfoRow`、`Hairline`、`MetricText`、`TopicChip`、`ChipRow` |
| `.../ui/components/AppBottomBar.kt` | `AppBottomBar(selected, onSelect)`；`BottomBarItem` 用 `animateColorAsState` 把选中项背景渐变到实心 `primary`、内容到 `onPrimary`，选中时展开文字 |
| `.../ui/wiki/WikiKindStyle.kt` | `pageKindContainer(kind)` / `pageKindContent(kind)`：六种页面类型映射到品牌蓝四档（总览 / 对比 = primaryContainer、概念 = secondaryContainer、计划 / 实体 = tertiaryContainer、其他 = surfaceContainerHighest）；手机卡片、详情头卡、桌面列表行共用 |
| `.../ui/desktop/DesktopKit.kt` | 桌面「纸与墨」层：`PaperSheet`（`surface` 纸面 + 浅色 14dp 靛蓝柔影 + 发丝边；深色仅描边）、`DesktopRow`（悬停 5% 墨色 / 选中 10% 主色浅底，`showIndicator` 默认画左侧 3dp 指示条、侧栏传 `false`）、`DesktopSectionLabel`（10.5sp / 字距 1.4sp 微型标签）、`DesktopCount`（圆角计数徽标）、`DesktopIconButton`（28dp，悬停 6% 浅底）、`DesktopPrimaryButton`（8dp 圆角方钮：悬停向 onPrimary 推 10%、按下 18%；`filled=false` 为幽灵按钮）、`DesktopSearchField`（36dp 浅底、10dp 圆角，聚焦回纸白 + 主色描边 + 3dp 光环）、`ReadingColumn`（限宽 720 + 左右 44dp）、`DesktopStat`（19sp 半粗 + 10.5sp 说明）、`DesktopKeyValue`（发丝线键值行） |

### 屏幕文件

| 文件 | 关键实现 |
| --- | --- |
| `ui/notes/NotesListScreen.kt` | `HeroHeader`（`header` 里放 `BrandMark` + `PLUME`）+ `PillSearchField` + `SectionHeader`；`NoteCard` 用 `AppCard` + `pressScale`，左侧 `Border.accent` 渐变条靠 `Row(Modifier.height(IntrinsicSize.Min))` 撑满，列表项挂 `Modifier.animateItem()`；私有 `CreateNoteFab` 用 56dp `Surface(onClick)` + 品牌渐变底 |
| `ui/note/NoteEditorScreen.kt` | 两个 `BasicTextField`（标题 headlineMedium、正文 bodyLarge）+ `SaveButton`（胶囊，禁用态 `surfaceContainerHigh`）+ `EditorFooter` |
| `ui/settings/SettingsScreen.kt` | `BrandCard`（`BrandSurface` + 白色纸飞机）、`SettingsGroup(title, icon)` 用 `AppCard`、私有 `ThemeSegmentedControl`（每段 `animateColorAsState`） |
| `ui/wiki/WikiListScreen.kt` | `WikiHero` 改用共享 `HeroHeader`（`header` 里是「百科」+ 图谱 / 体检入口）；`HubCard` / `PageCard` / `SearchHitCard` / `SourcesSummaryCard` 全部走 `AppCard`；类型配色走 `pageKindContainer` |
| `ui/wiki/WikiPageScreen.kt` | `PageHeadCard`（`AppCard(color = pageKindContainer(kind))`）、`SectionTitle(icon, text, count)`、`LinkRow`（`AppCard`，`Radius.md`） |
| `ui/wiki/WikiGraphScreen.kt` | Canvas 320dp：页面内环、源文件外环，边用 `quadraticTo` 弯曲（Citation bend 0.14 / CrossRef 0.24），节点半径按度数 4.5–8dp，页面用 `primary`、源文件用 `tertiary` |
| `ui/wiki/WikiLintScreen.kt` | `HeroHeader` + `SectionHeader` + `FindingCard`（`AppCard` + 左侧 4dp 严重度色条；错误取 `colorScheme.error`，提醒取 `LocalPlumePalette.current.warn`） |
| `ui/wiki/WikiOrbitScreen.kt` | 深靛径向底 + 立方体线框 / 引用边 / 节点三档品牌蓝；`nodeColor()` 与列表徽章同一套语义 |
| `ui/wiki/MarkdownBody.kt` | `MarkdownBody(body, modifier, imageStore, bodyStyle)`；代码块加 1dp 描边、引用块竖条改主色；`MdTable` 按内容估算列宽，容器横向滚动并在可继续滚动时右侧渐隐 |
| `ui/desktop/DesktopWorkspace.kt` | `BoxWithConstraints` 内做响应式分栏；响应式：`maxInspector = maxWidth - sidebarWidth - list - 440`（≥240dp），`maxList` 同样留 440dp 正文（≥280dp）；`PaperSheet` 包裹列表/详情/信息栏（窗口四边与纸缝 10dp）；`ResizeHandle`（9dp 缝隙命中区，悬停/拖动才显示 3×56dp 主色条，`onDragEnd` 落盘）；设置页 = 居中 800dp 纸 · 不显示页签条；`DesktopSidebar`（品牌区 52dp + 导航 + 可滚动分组 + 底部工具）、`DesktopTabStrip` / `DesktopTabItem`（38dp 小书签，激活 `surfaceContainerHigh` 8dp 圆角片 + 发丝线） |
| `ui/desktop/DesktopWorkspacePanes.kt` | `DesktopListPane`（56dp 栏头标题 15sp + `DesktopCount` + `DesktopSearchField` + 主色浅底筛选标签 + `NoteRow` / `PageRow`）、`DesktopInspector`（三列统计 + 键值行）、`DesktopSettingsPane`（760dp 列 + 浅底 mono 值胶囊）、`DesktopEmptyDetail` / `EmptyState`（380dp，可带 `hint`） |
| `ui/desktop/DesktopNoteEditor.kt` | 工具栏 56dp + `DesktopSegmented`（8dp 圆角浅槽白滑块）+ `ReadingColumn` 编辑区 + 30dp 状态栏（主色小圆点 + 已保存 / 字数·Ctrl+S） |
| `ui/desktop/DesktopWikiPane.kt` | `DesktopWikiPagePane(..., onOpenPage)`：56dp 头（Kind 徽标 + 缩略路径 + 分享）、`ReadingColumn` 正文（`bodyLarge`）、引用来源页码 `maxLines = 1 / softWrap = false`、被引用行可点击跳转 |
| `App.kt` | 用 `AnimatedContent(targetState = navigator.current, ...)` 包住 `when (screen)`，`transitionSpec` 按 `navigator.lastAction`（Push / Pop / Switch）选方向并在 `reducedMotion` 为真时退化为 `EnterTransition.None togetherWith ExitTransition.None`；把 `themeMode` 与 `motion` 映射为 `PlumeTheme(darkTheme, reducedMotion)`；新增可选参数 `startScreen: Screen = Screen.Notes` |
| `composeApp/src/desktopMain/kotlin/com/asd/plume/main.kt` | 读环境变量 `PLUME_START`（`wiki` / `graph` / `lint` / `settings` / `page`）直接打开对应屏幕，用于截图与视觉走查 |
| `iosApp/iosApp/Assets.xcassets/AccentColor.colorset/Contents.json` | iOS 强调色补成图标主色 `#434CD6`（原来留空，系统默认蓝） |

## 数据流

无新增业务状态：所有屏幕仍然只依赖 `AppContainer` 暴露的 `Flow`（`observeNotes` / `observePages` / `observeSources` / `observeGraph`）与 `AppSettings.themeMode`；
设计系统纯粹是「表现层映射」——颜色与排版由 `MaterialTheme` 提供给所有组件，品牌色由 `LocalPlumePalette` 提供；主题切换时 `PlumeTheme` 重建 ColorScheme / Typography / Shapes 与 palette，界面即时换肤。

## 边界与未实现

- **配色**：品牌五色不随主题变化（图标本身没有浅深两版），头图与品牌卡因此在深色下也是同一块靛蓝；页面类型只靠品牌蓝四档区分，不再用色相区分（类型多时靠图标与文字补足）。
- **提醒色**：琥珀是唯一不属于图标的色相，只出现在体检的 WARN 与图例里，不参与按钮、选中与导航。
- **图标**：手绘线性图标集，只覆盖当前用到的 19 个语义；新增图标要在 `AppIconKind` 与 `Canvas` 绘制分支里同时加。
- **头图纹样**：光带、柔光与速度虚线按比例绘制在固定位置，不随窗口宽度重排；极窄窗口下速度虚线会贴近右下圆角。
- **图谱**：固定圆环布局，不支持拖拽/缩放/力导向；节点多时（>40）会拥挤。
- **表格**：窄侧栏下表格按「内容估算列宽 + 横向滚动」呈现，右侧渐隐提示可滚，不做单元格换行压缩（避免每行只剩 3–4 个字）。
- **深色主题**：文字颜色依赖 `PlumeTheme` 提供的 `LocalContentColor`；新增自绘布局若包在 `MaterialTheme` 之外，需要自己指定 `color`。
- **纸面工作台（桌面 v2）**：`PaperSheet` 的投影只在浅色主题生效（深色用 `outlineVariant` 描边分层）；纸缝手柄静止时完全透明，9dp 命中区即视觉上的 10dp 纸缝；`DesktopTabStrip` 关闭键固定占 22dp，只在激活 / 悬停时绘制，避免页签左右抖动；窗口变窄仍按「先压信息栏、再压列表、正文 ≥ 440dp」处理，纸面内边距不随窗口变化。
- **桌面截图重拍方式**：`PLUME_START` 只覆盖初始屏幕（`notes` / `wiki` / `page` + `PLUME_PAGE` / `settings` / `graph` / `lint`）；锁屏状态下无法点击操作，用 `PrintWindow(flags=2)` 抓帧；若窗口刚重排过出现旧帧条带，先 `ShowWindow(hidden)` 再 `ShowWindow(show)` 强制新帧后重抓。
- **加载态**：仓库是同步内存/本地查询，没有骨架屏；未来接远端同步时需要 `Shimmer` 组件。
- **无障碍**：图标按钮都有 `contentDescription`，但自定义 Canvas 图标没有语义描述细节；对比度按令牌取值（主色白字约 6.5:1、正文对底 ≥ 6:1），尚未做自动化对比度检测。
- **平台差异**：iOS 使用同一套 Compose 渲染；鸿蒙走 CPF-KMP-CMP fork，字体回退由系统决定（已验证渲染一致）。
- **截图**：桌面四张 `desktop-workspace-*.png`（`notes` / `wiki` / `wiki-page` / `settings`）已于 2026-12-16 按「配色对齐 + 动效/交互规范」改版后的最终样式重拍（1440×900，截图里设置页可见「减少动态效果」分段）；手机 / 鸿蒙截图仍是改版前配色，待重拍。

## 验证方式

```bash
# 1) 单元测试 + Android 打包
./gradlew.bat :composeApp:desktopTest :androidApp:assembleDebug

# 2) 鸿蒙共享代码编译（验证 commonMain 没有 Java 专有 API）
cd harmony && ./gradlew.bat :shared:compileKotlinOhosArm64

# 3) 桌面截图（启动即打开指定屏幕）
PLUME_START=wiki ./gradlew.bat :composeApp:run
```

- 2026-11-26：`desktopTest` 46 例绿，APK 12,126,215 B；`compileKotlinOhosArm64` BUILD SUCCESSFUL。
- 2026-12-05：桌面三栏与共用组件按「简洁精美」重排；`:composeApp:compileKotlinDesktop` BUILD SUCCESSFUL，1280×860 与 1264×861 实机走查（浅色 + 深色）通过。
- 2026-12-08：配色改版为图标色板（本文档当前版本）。`:composeApp:compileKotlinDesktop` BUILD SUCCESSFUL（仅原有弃用告警）；`:composeApp:desktopTest` 30 个测试类 **213 tests / 0 failures**；`:shared:compileKotlinOhosArm64` BUILD SUCCESSFUL（1m 2s，仅原有告警）。**实机走查与截图未做**——本轮只做了编译与单测，`docs/screenshots/` 下的桌面 / 手机 / 鸿蒙截图仍是旧配色，需要按上面的命令重拍。
- 2026-12-15：桌面 v2「纸面工作台」视觉语言落地（`PaperSheet`、`DesktopKit` 圆角/密度统一、侧栏与页签条重做、空态 `hint`）。`:composeApp:compileKotlinDesktop` BUILD SUCCESSFUL、`:composeApp:desktopTest` 30 个测试类 **213 tests / 0 failures**、`:composeApp:createDistributable -x downloadWix` BUILD SUCCESSFUL。桌面四张 1440×900 截图按 `PLUME_START=notes/wiki/page/settings` 重拍：`desktop-workspace-notes.png`、`desktop-workspace-wiki.png`、`desktop-workspace-wiki-page.png`、`desktop-workspace-settings.png`。本轮桌面被锁屏，**未做交互级实机走查（悬停/拖拽/深色切换）**，只做了四屏静态验收；手机 / 鸿蒙截图仍是旧配色。
- 2026-12-16：品牌配色对齐 + 动效 / 交互规范落地（见 [ui-polish.md](ui-polish.md)：`Motion` 令牌、方向感知转场、按压缩放、`ReducedMotion` expect/actual、`SlidingSegmented`、浅/深色阶整体提亮）。`:composeApp:compileKotlinDesktop` BUILD SUCCESSFUL；`:composeApp:desktopTest` 31 个测试类 **216 tests / 0 failures**（新增 `NavigatorTest` 3 例）；`:androidApp:assembleDebug`、`harmony/:shared:compileKotlinOhosArm64`、`:composeApp:createDistributable -x downloadWix` 均 BUILD SUCCESSFUL；四张桌面 1440×900 截图按 `PLUME_START=notes/wiki/page/settings` 重拍。桌面仍被锁屏，**未做交互级走查**（动效手感、滑块、深色切换需解锁后补看）；iOS 未编译。
- 踩坑记录：`commonMain` 不能引用 `java.lang.Math`（Kotlin/Native 无此类），数学函数统一用 `kotlin.math`；`PlumeTheme` 若只调 `MaterialTheme`，`LocalContentColor` 是黑色，深色主题会出现「深底黑字」；`desktopTest` 的结果若用 `gradlew -q` 静默运行则看不到汇总，需读 `composeApp/build/test-results/desktopTest/TEST-*.xml` 统计 tests / failures。

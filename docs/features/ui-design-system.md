# 设计系统与界面重构

## 目标

把脚手架阶段的 Material 默认外观，升级成一套有品牌感、信息层级清晰的视觉语言：

- **配色即图标**：整套色板取自应用图标（`docs/branding/app-icon.png`）——纸飞机三档蓝（深靛 `#2B309E` / 靛蓝 `#434CD6` / 长春花 `#7C89FF`）与底纸浅蓝（`#E9F0FF → #CEE0FF`）。界面里不再出现图标之外的色相；唯一的例外是体检「提醒」的琥珀，它是状态色而不是品牌色。**桌面 v4 起台面改用暖纸中性色，v5 起侧栏、顶栏也并入同一族**（暖沙画布 `#EFEAE1` / 索引纸 `#F7F3EB` / 暖白 `#FFFEFB`），靛蓝只留给品牌标、主按钮、链接、选中指示条与焦点——不再给整屏染色。
- **科技感来自克制**：靛蓝渐变 + 图标同款的斜向柔光带与速度虚线、1dp 描边代替阴影、聚焦光环、实心主色的选中态；深色主题是**墨棕**（暖黑纸面 + 浅靛主色），不再是深空蓝；切换主题时层级连续：浅色是暖纸（侧栏 / 顶栏 = 画布），深色是墨棕（侧栏 `#141311`、顶栏 `#171614`）。
- **跨端一致**：所有样式与组件都在 `commonMain`，Android / iOS / Desktop / HarmonyOS 共用同一份代码。
- **零图标依赖**：CMP 1.12.2 没有 `material-icons-extended`（坐标 404），图标全部用 `Canvas` 手绘，避免版本耦合。
- **有设计令牌**：颜色、字号、间距、圆角、描边集中定义，屏幕里不再出现散落的魔法值。
- **动效克制**：只保留转场、选中态、按压态三处动画；时长、缓动与按压缩放统一取自 `Motion` 令牌，规范见 [ui-polish.md](ui-polish.md)。
- **桌面与移动共用一套词汇**：同一批组件在桌面上换成「56dp 工具栏 / 34dp 行高 / 悬停浅底 + 左侧指示条 / 阅读限宽 736dp」的密度，而不是另起一套控件。
- **统一暖色（2026-12-17，桌面 v5）**：桌面只有一族暖色、三块平铺相接的台面——**暖沙侧栏（`SideRail`，= 画布 `background`）+ 暖沙索引纸（列表）+ 暖白稿纸（详情 / 设置）**，中间只隔 1dp 发丝线，不再有浮起的圆角卡片与投影（`PaperSheet` 已删除），也不再有深色墨栏；正文、按钮、标签、选中底色全部取 `MaterialTheme` 的暖中性色阶，深色主题按同一组角色换成墨棕色阶。窗口顶栏由应用自绘（`PlumeTitleBar`，40dp，`ChromePalette` 跟随主题：浅色 = 画布 + `onSurface` 字，深色 = 暗色顶边；品牌 + 文件 / 编辑 / 视图 / 帮助 + 最小化 / 最大化 / 关闭），不再使用 AWT 原生标题栏与 `MenuBar`；交互原语（行、按钮、搜索框、页签、分段）统一 8–12dp 圆角 + 轻悬停，主按钮是唯一胶囊。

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
| 桌面三栏 | 三块平铺台面：**暖沙侧栏** `SideRail`（浅色 = `background #EFEAE1`；深色 `#141311`）→ **索引纸** 列表（浅色 `#F7F3EB`；深色 `surfaceContainerLow`）→ **稿纸** 详情（`surface`）；顶栏用同一档 `background`（深色 `#171614`），信息栏与列表同为索引纸，设置页单独铺满稿纸；分隔线 = 1dp 发丝（浅色 `outlineVariant`、深色侧栏 `#35312C`），分栏手柄的命中区就是线两侧各 5dp，悬停/拖动才浮出 3×56dp 圆角竖条（浅色一律主色；深色侧栏上浅靛 `#9AA3FF`）；行悬停 = 4% 墨色浅底、按压 7.5%、不画涟漪；列表选中项 = `surface` 白卡 + 发丝边 + 左侧 3dp 主色指示条 + 主色标题 |
| 桌面侧栏 | 随主题：浅色 `#EFEAE1`（= 画布 / 顶栏同色），深色 `#141311`（比稿纸再沉一档）；品牌区 64dp：`BrandMark` 30dp + 「羽记」15sp 字距 1.6sp（`SideRail.text` = `onSurface`）+ 副标「PLUME · 本地知识库」（`SideRail.faint`）+ 折叠键 `RailIconButton`；导航三项用 `RailRow`：浅色选中 = `surface` 白卡 + `outlineVariant` 发丝边 + 左侧 2.4×14dp 主色短竖线 + 主色字，未选 `onSurfaceVariant`（`#6B6457`），悬停 5% 墨色 / 按压 8.5%；深色沿用白墨叠加（悬停 5% / 选中 9%）+ 浅靛短竖线 + `#F0EBE1` / `#B9B1A3`；小节标签 `RailLabel`（10sp 字距 1.2sp，浅色 `onSurfaceVariant` 62%）；底部 1dp `outlineVariant` 分隔线 + 三个工具入口（引用图谱 / 结构体检 / 3D 知识网络） |
| 桌面列表 | 56dp 栏头：16sp 半粗标题 + 安静的数字 `DesktopCount`（11.5sp，不再套徽标）+ ⓘ + 「+ 新建」（仅笔记，靛蓝胶囊 `DesktopPrimaryButton`）；38dp `DesktopSearchField`（`surfaceContainer` 暖浅底、10dp 圆角，聚焦回 `surface` + 主色描边 + 3dp 光环）；筛选条件收成一枚主色浅底小标签 + 「清除」；笔记行 13.5sp 标题 / 10.5sp 相对时间 / 12.5sp 摘要两行 / 最多 3 个 `TagPill`（沙色底）；文档行 26dp 类型色块（7dp 圆角）+ 13.5sp 标题 + 11.5sp 摘要 |
| 桌面详情 | 页签条 40dp 贴稿纸顶：激活页签 `surface` 白底（与正文连成一片）+ 文字 `onSurface` 半粗 + **下沿 2dp 主色下划线**，未激活透明底 + `onSurfaceVariant`，关闭键只在激活或悬停出现（固定占位避免抖动）；没有打开页签时整条不占位；笔记工具栏 56dp：`DesktopSegmented`（8dp 圆角 `surfaceContainerHigh` 浅槽 + 白色滑块 + 发丝描边，12sp）/ 删除 / 保存（靛蓝胶囊）；状态栏 30dp：主色小圆点 + 「已保存」/ 字数与 `Ctrl+S` 小字；文档头 56dp：Kind 徽标 + 缩略路径 + 分享；Markdown 表格按内容估宽 + 横向滚动 + 右侧渐隐 |
| 桌面信息栏 | 56dp 标题「信息」+ 关闭；三列统计 `DesktopStat`（19sp 半粗数字 + 10.5sp 说明）：文档 / 引用边 / 网络、字符 / 标签 / 段落；发丝分隔的键值行 `DesktopKeyValue`（更新时间 / 标识 / 引用 / 被引用）；当前文档标题 + 路径 + Kind 徽标；不显示在设置页 |
| 桌面设置 | 不参与三栏挤压，整页铺 `surface` 稿纸；居中 760dp 列（`padding 40/36`）：标题 30sp 半粗 + 13sp 副标「偏好、数据位置与版本信息。所有内容只保存在这台电脑上。」+ 行式设置项（标题 14sp + 12.5sp 说明，右列 `DesktopSegmented` / 浅底 mono 值胶囊）+ 发丝线；上半区为主题与「减少动态效果」，下半区为数据位置 / 文件关联 / 关于 |
| 桌面空态 | 380dp 居中：`EmptyState` 圆底图标 + 标题 + 一行说明 + `hint` 浅底小胶囊（如「Ctrl+F 搜索文档 · Ctrl+2 切到百科」） |
| 桌面窗口壳 | 无 AWT 标题栏 / 原生 `MenuBar`：`WindowDecoration.Undecorated()` + 自绘 `PlumeTitleBar`（40dp，`ChromePalette` 跟随主题：浅色 = 画布 `#EFEAE1` + `onSurface` 字 + `onSurfaceVariant` 菜单字 + `outlineVariant` 发丝线；深色 = `#171614` 墨色顶边 + `#F0EBE1` 字）：左侧 `BrandMark` 20dp + 「羽记」13sp 半粗字距 2sp + 1×14dp 发丝分隔 + 四个菜单钮（文件 / 编辑 / 视图 / 帮助；26dp 高、6dp 圆角、12.5sp Medium，悬停/展开 5.5% 墨色浅底 + 主文字色）；下拉面板 256dp、12dp 圆角、`scheme.surface` 纸色、14dp 柔影 + 发丝边，行 32dp/7dp 圆角、12.5sp，右侧 10.5sp 淡色快捷键，危险项用 `error`；右侧三个 46dp 宽窗口钮（14dp 手绘线稿：最小化 / 最大化-还原 / 关闭），悬停 5.5% 墨色 / 按压 9% 墨色（深色为 7% / 12% 白），关闭悬停 `#C4423C`、按压 `#A8362F`、图标转纯白；品牌区与空白区可拖拽移窗、双击切换最大化 / 还原 |

## 代码设计

### 设计令牌

| 文件 | 内容 |
| --- | --- |
| `composeApp/src/commonMain/kotlin/com/asd/plume/ui/theme/Motion.kt` | `Motion`（Fast 140 / Standard 220 / Emphasized 320；Ease / Decelerate / Accelerate；PressedScale 0.975）、`LocalReducedMotion`、`Modifier.pressScale`、`Modifier.pressableClick`；详见 [ui-polish.md](ui-polish.md) |
| `composeApp/src/commonMain/kotlin/com/asd/plume/ui/theme/Dimens.kt` | `Spacing`（xs 4 / sm 8 / md 12 / lg 16 / xl 24 / xxl 32 / listBottom 112 / screenHorizontal 16）、`Radius`（xs 8 / sm 10 / md 12 / card 16 / hero 24）、**`Border`（hairline 1 / accent 3）**、`IconSize`（sm 16 / md 20 / lg 24 / hero 40）、`DesktopMetrics`（headerHeight 56 / tabStripHeight 40 / railPadding 12 / rowHeight 34 / readingMaxWidth 700 / readingPadding 40 / iconButton 28 / handleWidth 10；`sheetInset` 已随 `PaperSheet` 删除） |
| `.../ui/theme/Theme.kt` | `Brand`（图标五色：IndigoDeep `#2B309E` / Indigo `#434CD6` / Periwinkle `#7C89FF` / PaperTop `#E9F0FF` / PaperBottom `#CEE0FF`，与 `.tools/make-icon.js` 的 `C` 一一对应）、`PlumePalette` + `LocalPlumePalette`（品牌五色固定；`warn` / `warnContainer` / `onWarnContainer` 随主题）、`LightColors`（暖纸：primary `#434CD6`、onPrimary `#FFFFFF`、primaryContainer `#E1E6FF`、secondaryContainer `#F1ECE2`、tertiary `#2563EB`、**background `#EFEAE1`、surface `#FFFEFB`、surfaceVariant `#EDE7DB`、容器阶 surfaceContainerLowest `#FFFFFF` / Low `#F7F3EB` / Container `#F2EEE6` / High `#EAE4D8` / Highest `#E3DCD0`**、outline `#A39B8B`、outlineVariant `#E3DCCF`、onSurface/onBackground `#1D1B17`、onSurfaceVariant `#6B6457`；`error` 等状态色沿用 M3）、`DarkColors`（墨棕：primary `#A9B1FF`、onPrimary `#1B2166`、primaryContainer `#3B42B8`、background `#121110`、surface `#1D1B18`、onSurface/onBackground `#EEE9DF`、onSurfaceVariant `#A9A193`、容器阶 Lowest `#0E0D0C` / Low `#161513` / Container `#211F1B` / High `#282520` / Highest `#322E27`、outlineVariant `#38342D`）、`AppTypography`（displaySmall 32sp Bold … labelSmall 11sp；bodyLarge 15/24、bodyMedium 14/22、bodySmall 12/19）、`AppShapes`（6/8/10/14/18/26dp）、`PlumeTheme(darkTheme, reducedMotion, content)`——先 `CompositionLocalProvider(LocalPlumePalette, LocalReducedMotion)`，再 `MaterialTheme`，**内部包一层 `Surface(background/onBackground)` 提供 `LocalContentColor`**，否则深色下未显式写 `color` 的文字会落回黑色；`reducedMotion` 默认 `false`，见 [ui-polish.md](ui-polish.md) |
| `.../ui/components/AppIcons.kt` | `enum class AppIconKind { Notes, Wiki, Settings, Search, Plus, Graph, Lint, Back, Forward, Tag, Trash, Close, Sparkle, Source, Clock, Share, Account, Info, Plume }` + `AppIcon(kind, modifier, size, tint)`；全部用 `Canvas` + `Stroke` 绘制，线宽按 `minDimension * 0.085f` 自适应；`Plume` 是与图标同向的纸飞机线稿 |
| `.../ui/components/Common.kt` | `BrandSurface`（靛蓝渐变 + `drawHeroMotif`：右上柔光、两道斜向柔光带、右下三道速度虚线）、`HeroHeader(title, subtitle, stats, header)`、`BrandMark`（渐变圆角块 + 纸飞机）、`StatPill`（玻璃胶囊：半透明底 + 细描边）、**`AppCard`（白面 + 1dp 描边）**、`PillSearchField`（描边，聚焦转主色）、`TagPill`、`AppBadge`、`SectionHeader`（左侧 3dp 主色短竖条 + 计数胶囊）、`EmptyState(icon, title, message, modifier, hint)`（圆底 + 细环 + 可选浅底提示胶囊）、`IconAction`、`RoundIconAction`、`InfoRow`、`Hairline`、`MetricText`、`TopicChip`、`ChipRow` |
| `.../ui/components/AppBottomBar.kt` | `AppBottomBar(selected, onSelect)`；`BottomBarItem` 用 `animateColorAsState` 把选中项背景渐变到实心 `primary`、内容到 `onPrimary`，选中时展开文字 |
| `.../ui/wiki/WikiKindStyle.kt` | `pageKindContainer(kind)` / `pageKindContent(kind)`：六种页面类型映射到品牌蓝四档（总览 / 对比 = primaryContainer、概念 = secondaryContainer、计划 / 实体 = tertiaryContainer、其他 = surfaceContainerHighest）；手机卡片、详情头卡、桌面列表行共用 |
| `.../ui/desktop/DesktopKit.kt` | 桌面「暖纸」层：`SideRail`（随主题的侧栏配色，全为 `@Composable` getter：dark = `background.luminance() < 0.25f`；浅色取 `MaterialTheme` 的 `background #EFEAE1` / `onSurface` / `onSurfaceVariant` / `surface` / `primary` / `outlineVariant`（`divider` 70%、`selectedBorder` 80%），另含 `hover` 5% 墨、`pressed` 8.5% 墨、`faint` 66%、`dim` 62%；深色用 `#141311` / `#F0EBE1` / `#B9B1A3` / `#8E877A` / `#6E685D` / `0x0DFFFFFF` / `0x1AFFFFFF` / `0x17FFFFFF` / `#9AA3FF` / `#35312C`）、`RailRow`（侧栏行：选中背景 `SideRail.selected`，浅色白卡 + 发丝边 + 左侧 2.4×14dp 主色短竖线；深色白墨叠加 + 浅靛竖线。注意 `drawBehind { }` 不是组合上下文，`SideRail.accent` 要先在函数体里读成局部值）、`RailIconButton`（28dp 折叠键）、`DesktopRow`（悬停 4% 墨色 / 按压 7.5% / 选中 `selectedContainer` 或 7% 主色，`selectedBorder` 给选中项补发丝边，`showIndicator` 画左侧 3dp 指示条）、`DesktopSectionLabel`（10sp / 字距 1.6sp 微型标签）、`DesktopCount`（11.5sp Medium 安静数字）、`DesktopIconButton`（28dp，悬停 6% 浅底）、`DesktopPrimaryButton`（唯一胶囊钮：实心 `primary` + onPrimary 字，悬停向 onPrimary 推 10%、按下 18%，禁用 5.5% 墨；`filled=false` 幽灵）、`DesktopSearchField`（38dp 暖浅底、10dp 圆角，聚焦回 `surface` + 主色描边 + 3dp 光环）、`ReadingColumn`（限宽 700 + 左右 40dp）、`DesktopStat`（19sp 半粗 + 10.5sp 说明）、`DesktopKeyValue`（发丝线键值行） |
| `.../ui/desktop/PlumeTitleBar.kt`（`desktopMain`） | 自绘窗口顶栏 `PlumeTitleBar(windowState, window, darkTheme, menus, onClose)`：`TitleBarHeight 40.dp`、`ChromePalette(background, divider, text, muted, faint, hairline, hover, pressed, closeHover, closePressed)`、`chromePalette()`（浅色由 `MaterialTheme` 推出：`background` / `onSurface` / `onSurfaceVariant` / `onSurfaceVariant` 62% / `outlineVariant` 70%·80% / `onSurface` 5.5%·9%；深色返回 `darkChromePalette`：`#171614` / `0x12FFFFFF` / `#F0EBE1` / `#B6AEA0` / `#8E877A` / `0x1FFFFFFF` / `0x12FFFFFF` / `0x1FFFFFFF`）、`LocalChromePalette`（`compositionLocalOf`，`PlumeTitleBar` 内用 `CompositionLocalProvider` 下发，子组件 `ChromeMenuButton` / `ChromeWindowButton` 读 `LocalChromePalette.current`）；`PlumeTheme(darkTheme)` 内取色，最外层先钉死 `height(40.dp)` 再套主题（否则 `PlumeTheme` 的 `fillMaxSize` Surface 会在 Column 里吃掉整窗高度）；`ChromeMenuItem(label, shortcut, danger, onClick)`、`ChromeMenu(label, items)`（`null` = 分隔线）；`Modifier.chromeDrag` 处理拖拽与双击最大化：位置 = 按下时 `window.location` + `MouseInfo` 指针屏幕总位移（锚点式绝对定位，不累加 `dragAmount`，避免窗口跟随后相对坐标反向变化造成的抖动），最大化起拖先还原并重新取锚点；`ChromeMenuButton` 用 Material3 `DropdownMenu`（256dp 宽、12dp 圆角、4dp 偏移）；`ChromeWindowButton` 用 Canvas 画最小化 / 最大化 / 还原 / 关闭四个线稿图标 |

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
| `ui/desktop/DesktopWorkspace.kt` | `BoxWithConstraints` 内做响应式分栏：`maxInspector = maxWidth - sidebarWidth - list - 440`（≥240dp），`maxList` 同样留 440dp 正文（≥280dp）；三块平铺台面（`SideRail.background` 侧栏 / `listPaper` 索引纸 `#F7F3EB`（深色 `surfaceContainerLow`）/ `surface` 稿纸），`railBg = SideRail.background` 同时给 `ResizeHandle(backdrop = railBg, line = SideRail.divider)`；`ResizeHandle`（10dp 命中区 + 静止 1dp 发丝线，悬停/拖动才显示 3×56dp 圆角竖条：浅色 `primary`，深色侧栏上 `SideRail.accent`）；设置页 = 整页铺 `surface` · 不显示页签条；`DesktopSidebar`（品牌区 64dp + 导航 `RailRow` + 可滚动 `RailLabel` 分组 + 1dp `SideRail.divider` 分隔线 + 底部工具 `RailRow`，全部颜色取 `SideRail.*`）；`DesktopTabStrip` / `DesktopTabItem`（40dp，激活 `surface` 白底 + 2dp 主色下划线，未激活透明底；关闭键仅在激活/悬停绘制） |
| `ui/desktop/DesktopWorkspacePanes.kt` | `DesktopListPane`（56dp 栏头标题 15sp + `DesktopCount` + `DesktopSearchField` + 主色浅底筛选标签 + `NoteRow` / `PageRow`）、`DesktopInspector`（三列统计 + 键值行）、`DesktopSettingsPane`（760dp 列 + 浅底 mono 值胶囊）、`DesktopEmptyDetail` / `EmptyState`（380dp，可带 `hint`） |
| `ui/desktop/DesktopNoteEditor.kt` | 工具栏 56dp + `DesktopSegmented`（8dp 圆角 `surfaceContainerHigh` 浅槽 + 白色滑块 + 发丝描边）/ 删除 / 靛蓝胶囊保存 + `ReadingColumn` 编辑区（`heightIn(min = 320.dp)`，不再固定 560dp；正文 16sp/行高 29sp）+ 30dp 状态栏（主色小圆点 + 已保存 / 字数·Ctrl+S） |
| `ui/desktop/DesktopWikiPane.kt` | `DesktopWikiPagePane(..., onOpenPage)`：56dp 头（Kind 徽标 + 缩略路径 + 分享）、`ReadingColumn` 正文（标题 30sp 半粗 + 18sp 副题 + 12.5sp 日期 + `TagPill`）、引用来源页码 `maxLines = 1 / softWrap = false`、被引用行可点击跳转 |
| `App.kt` | 用 `AnimatedContent(targetState = navigator.current, ...)` 包住 `when (screen)`，`transitionSpec` 按 `navigator.lastAction`（Push / Pop / Switch）选方向并在 `reducedMotion` 为真时退化为 `EnterTransition.None togetherWith ExitTransition.None`；把 `themeMode` 与 `motion` 映射为 `PlumeTheme(darkTheme, reducedMotion)`；新增可选参数 `startScreen: Screen = Screen.Notes` |
| `composeApp/src/desktopMain/kotlin/com/asd/plume/main.kt` | 读环境变量 `PLUME_START`（`wiki` / `graph` / `lint` / `settings` / `page`）直接打开对应屏幕，用于截图与视觉走查；`Window(decoration = WindowDecoration.Undecorated(), ...)` 去掉系统标题栏/边框，内容为 `Column { PlumeTitleBar(...); Box(weight 1f) { App(...); CloseRequestDialog(...) } }`；`buildChromeMenus(bus, openNewWindow, shell)` 构造四个 `ChromeMenu`（文件/编辑/视图/帮助，含快捷键展示文案；退出与危险项用 `danger = true`）；`handleWindowKeyEvent(event, bus, shell)` 兜底窗口级快捷键（`Ctrl+Shift+D` 打开数据目录、`Ctrl+Q` 退出）；`onCloseRequest` 统一走 `requestClose`（主窗口三态确认 / 最小化，附加窗口直接关） |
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
- **统一暖色（桌面 v5，2026-12-17）**：`SideRail` 与 `ChromePalette` 都随主题：浅色取 `MaterialTheme` 的暖纸色阶（侧栏 / 顶栏 = 画布 `background #EFEAE1`，`selected = surface` 白卡 + `outlineVariant` 发丝边 + 主色指示条），深色沿用 v4 暗色阶（侧栏 `#141311`、顶栏 `#171614`、稿纸 `#1D1B18`、浅靛 `#9AA3FF`）。`SideRail` 的属性是 `@Composable` getter，只能在组合上下文读：`drawBehind { }` / `Canvas` lambda 里要先在函数体取成局部变量再用。`PaperSheet`、`sheetInset` 已删除，三块台面之间只靠 1dp 发丝线与色温差分层（不再有投影）。分栏手柄的 10dp 命中区 = 发丝线两侧各 5dp，静止时只看到 1dp 线。`DesktopTabStrip` 关闭键固定占位、只在激活 / 悬停时绘制，避免页签左右抖动；没有页签时整条不渲染。窗口变窄仍按「先压信息栏、再压列表、正文 ≥ 440dp」处理。
- **自绘窗口壳**：去掉原生标题栏与 `MenuBar` 后，窗口最小宽度、拖拽移窗、双击最大化、四边缩放命中区、窗口级快捷键都由应用自己负责；右键系统菜单、Aero Snap / Win+方向键、任务栏缩略图按钮等系统集成不再可用（拖拽靠 `Modifier.chromeDrag` 以屏幕绝对指针锚点手动搬窗口位置，最大化时起拖会先还原；不要改回累加 `dragAmount`，那会抖动）。下拉菜单用 Material3 `DropdownMenu` + `scheme.surface`，与稿纸同色；`ChromeWindowButton` 的「还原」图标用 `chrome.background` 遮挡后方框线稿。`PlumeTitleBar` 位于 `desktopMain`，移动端不参与编译。
- **桌面截图重拍方式**：`PLUME_START` 只覆盖初始屏幕（`notes` / `wiki` / `page` + `PLUME_PAGE` / `settings` / `graph` / `lint`）；锁屏状态下无法点击操作，用 `PrintWindow(flags=2)` 抓帧；若窗口刚重排过出现旧帧条带，先 `ShowWindow(hidden)` 再 `ShowWindow(show)` 强制新帧后重抓。
- **加载态**：仓库是同步内存/本地查询，没有骨架屏；未来接远端同步时需要 `Shimmer` 组件。
- **无障碍**：图标按钮都有 `contentDescription`，但自定义 Canvas 图标没有语义描述细节；对比度按令牌取值（主色白字约 6.5:1、正文对底 ≥ 6:1），尚未做自动化对比度检测。
- **平台差异**：iOS 使用同一套 Compose 渲染；鸿蒙走 CPF-KMP-CMP fork，字体回退由系统决定（已验证渲染一致）。
- **截图**：桌面四张 `desktop-workspace-*.png`（`notes` / `wiki` / `wiki-page` / `settings`）+ 深色 `desktop-workspace-dark.png` 已于 2026-12-17 按 v5「统一暖色 + 自绘顶栏」重拍（1440×900，含暖沙顶栏、暖沙侧栏与暖纸台面）；手机 / 鸿蒙截图与 README 画廊仍是旧配色，待重拍。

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
- 2026-12-16（v4）：桌面重做为「墨栏纸面 + 自绘顶栏」——`Theme.kt` 换成暖纸 / 墨棕色阶并补深色对；`DesktopKit` 新增 `InkRail` / `RailRow` / `RailIconButton` 并删除 `PaperSheet`；`DesktopWorkspace` 改成三块平铺台面 + 墨栏 + 白卡选中；新增 `desktopMain/.../ui/PlumeTitleBar.kt`，`main.kt` 换 `WindowDecoration.Undecorated()` + 自绘顶栏 + `ChromeMenu`，删除原生 `MenuBar`；列表选中加 `selectedContainer = surface` + `selectedBorder`；激活页签改 2dp 主色下划线；编辑器正文 16sp/`heightIn(min = 320.dp)`、预览 `bodyLarge`。验证：`:composeApp:compileKotlinDesktop` / `:composeApp:compileAndroidMain` BUILD SUCCESSFUL；`:composeApp:desktopTest` **31 suites / 216 tests / 0 failures**；`:composeApp:createDistributable -x downloadWix` BUILD SUCCESSFUL；打包产物 1440×900 实机（解锁桌面，真点击切换深色并切回）走查：笔记 / 百科列表 / 文档页 / 设置 / 深色设置 / 深色笔记六屏截图通过。截图另存 `desktop-workspace-*.png`。iOS 与鸿蒙本轮未重编译。
- 2026-12-17（v4 修正）：`PlumeTitleBar.kt` 的 `chromeDrag` 由「累加 `dragAmount`」改为「屏幕绝对指针锚点」定位，修复拖动顶栏移窗时的抖动。验证：`:composeApp:compileKotlinDesktop` BUILD SUCCESSFUL；`:composeApp:createDistributable -x downloadWix` BUILD SUCCESSFUL；打包产物用 Win32 鼠标事件合成拖动回归：水平 200px / 20 步窗口左缘每步 +10px（1:1 单调）、反向斜拖同步线性、双击顶栏最大化 2560×1440 / 再双击还原、还原后续拖仍 1:1。
- 2026-12-17（v5）：按用户「界面上统一色」反馈，把侧栏与自绘顶栏并入暖纸色阶——`DesktopKit.kt` 的 `InkRail` → `SideRail`（`@Composable` getter，浅色取 `MaterialTheme` 令牌，深色沿用 `#141311` 等暗色值），`RailRow` 在浅色改为白卡 + 发丝边 + 主色竖线；`PlumeTitleBar.kt` 的 `ChromeColors` → `ChromePalette` + `chromePalette()` + `LocalChromePalette`，浅色顶栏 = 画布 `#EFEAE1`、深色仍 `#171614`；`DesktopWorkspace.kt` 的 `railInk` 改为 `SideRail.background`，手柄竖条浅色一律 `primary`。验证：`:composeApp:compileKotlinDesktop`、`:composeApp:desktopTest`（31 suites / 216 tests / 0 failures）、`:composeApp:createDistributable -x downloadWix` BUILD SUCCESSFUL；打包产物 1440×900 四屏 + 深色设置 / 笔记 + 浅色恢复走查 OK（`.tools/f-*.png`）。
- 踩坑记录：`commonMain` 不能引用 `java.lang.Math`（Kotlin/Native 无此类），数学函数统一用 `kotlin.math`；`PlumeTheme` 若只调 `MaterialTheme`，`LocalContentColor` 是黑色，深色主题会出现「深底黑字」；`desktopTest` 的结果若用 `gradlew -q` 静默运行则看不到汇总，需读 `composeApp/build/test-results/desktopTest/TEST-*.xml` 统计 tests / failures。

## 2026-12-18 v6 增量

- 桌面侧栏顶部去品牌行，换「＋ 新建笔记」按钮（v6 靛蓝实心块 → v7 白纸卡，见下），折叠键在其右。
- 自绘顶栏：logo 纯图标 + 5 个菜单（文件 / 编辑 / 视图 / 知识 / 帮助）；VSCode 风格菜单行（悬停整行浅底 / ✓ 开关列 / 快捷键右列 / 红色危险项）。
- 新增「资料库」入口与整屏页（PDF 预览、TXT 编辑、导入）；「引用图谱」顶部 3D 小图 + 全屏。
- 所有界面字面量走 `I18n.t(zh, en)`；中文 / English 即切即换（设置 → 界面语言）。

## 2026-12-22 v7 增量

- 侧栏「新建笔记」`SidebarNewNoteButton`：由靛蓝实心块改为与选中导航同材质的白纸卡——`scheme.surface` + `Border.hairline`（悬停 / 按下 `accent.copy(alpha = 0.45f)`）+ `RoundedCornerShape(Radius.sm)`，高 36dp、横 10/8dp 内距；`AppIcon(Plus, 14dp, tint = accent)` + 6dp + 13sp SemiBold `SideRail.text`「新建笔记」/「New Note」+ 弹性留白 + 右对齐 10.5sp `SideRail.dim`「Ctrl N」。按下底色 `SideRail.hover`。不再使用饱和底色；把「新建」从「主按钮」降为「安静的动作行」，让侧栏里只有一个靛蓝色块消失。深浅主题共用一套（深色走 `scheme.surface` / `outlineVariant`，验证截图 `v7-notes.png`、`v7-notes-dark.png`、`v7-zoom.png`、`v7-hover.png`）。
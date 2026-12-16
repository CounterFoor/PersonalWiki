# 界面精修：品牌配色、动效与交互规范

> 在 [ui-design-system.md](ui-design-system.md) 的令牌与组件之上，补一层**动效令牌**和**交互规范**，并把配色重新对齐图标。
> 本文既是这一轮改动的说明，也是后续新增界面时必须遵守的设计要求。

## 目标

1. **配色对齐品牌**：界面里的蓝只有一个来源，就是应用图标（[docs/branding/README.md](../branding/README.md) 第五节）。
2. **动画更顺**：时长与缓动集中成令牌；进入与退出、前进与返回各有各的运动方向；状态变化不再「啪」地跳。
3. **交互有反馈**：可点的东西按下去有手感，切换类控件能看出「从哪变到哪」。
4. **克制**：动效服务于理解，不做装饰性弹跳；任何循环动画都必须慢、淡、不抢文字；系统要求「减少动态效果」时全部让位。

## 一、配色要求

| 规则 | 说明 |
| --- | --- |
| 单一来源 | 品牌五色只在 `Theme.kt` 的 `Brand` 定义；组件里禁止再写十六进制蓝色，只能取 `MaterialTheme.colorScheme` 或 `LocalPlumePalette` |
| 浅色色阶 | 桌面 v4 起改为**暖纸**（全局生效）：画布 `#EFEAE1`，纸面 `#FFFEFB`，容器 `#F7F3EB → #F2EEE6 → #EAE4D8 → #E3DCD0`，描边 `#E3DCCF`，文字 `#1D1B17` / `#6B6457`；品牌靛蓝 `#434CD6` 只用于主按钮、链接、焦点、选中指示 |
| 深色色阶 | **墨棕**：底 `#121110`，纸面 `#1D1B18`，容器 `#161513 → #211F1B → #282520 → #322E27`，文字 `#EEE9DF` / `#A9A193`，主色 `#A9B1FF` |
| 容器色阶与图标 | 头图、品牌标仍用图标五色与靛蓝渐变；`surfaceContainer*` 不再等于图标底纸蓝，改由暖纸 / 墨棕中性色阶承担（胶囊、徽章、未选中 chip 的底色随容器阶）。桌面侧栏与自绘顶栏自 v5 起取画布同色（`SideRail` / `ChromePalette`，浅色 `#EFEAE1`；深色主题 `#141311` / `#171614`），索引纸 `#F7F3EB`（深色 `surfaceContainerLow`） |
| 状态色 | 琥珀只用于体检的「提醒」，错误红只用于错误；二者不参与按钮、选中与导航 |
| 品牌时刻 | 头图、品牌卡固定用靛蓝渐变，浅深主题下相同，文字固定白色 |
| 对比度 | 正文对底 ≥ 4.5:1，主色白字约 6.5:1；新增颜色必须自查对比度 |

颜色改动记录：

- 2026-12-16 初（图标色阶）：浅色画布 `#F4F7FF`、容器 `#F8FAFF → #F1F5FF → #E9F0FF → #DDE5FF`、描边 `#D6DEF6`、文字 `#141829` / `#56607F`；深色画布 `#090C18`、纸面 `#0D1120`、容器 `#141930 → #1B2140 → #252C52`、文字 `#E6E9F8` / `#A9B2D3`——用户反馈「颜色不太好看、整屏发蓝」，当天下午即被 v4 取代。
- 2026-12-16 v4「墨栏纸面」：整屏由蓝染改为暖纸 / 墨棕中性色阶（数值见上表），靛蓝收回到交互与品牌时刻；桌面加墨色侧栏与自绘墨色顶栏。`Theme.kt` 的浅 / 深色 `ColorScheme` 已按此更新。
- 2026-12-17 v5「统一暖色」：按用户「界面上统一色」的反馈，桌面侧栏与自绘顶栏也并入暖纸色阶——浅色侧栏 / 顶栏 = 画布 `#EFEAE1`，白卡选中 + 主色短竖线代替墨底浅靛字；深色主题保留暗色阶（侧栏 `#141311`、顶栏 `#171614`）。`InkRail` 改为 `SideRail`（`@Composable` getter）、`ChromeColors` 改为 `ChromePalette` + `chromePalette()` 随主题取值。

## 二、动效令牌

定义在 `ui/theme/Motion.kt`，屏幕代码里不再直接写 `tween(200)` 这类裸数字。

| 令牌 | 取值 | 用在哪 |
| --- | --- | --- |
| `Motion.Fast` | 140ms | 悬停、选中、聚焦等状态反馈；元素退出 |
| `Motion.Standard` | 220ms | 元素进入、尺寸与位置变化、分段控件文字渐变 |
| `Motion.Emphasized` | 320ms | 整页转场的位移 |
| `Motion.Ease` | `FastOutSlowInEasing` | 颜色、尺寸这类对称变化 |
| `Motion.Decelerate` | `cubic-bezier(0.05, 0.7, 0.1, 1)` | **进入**：先快后慢，像落定 |
| `Motion.Accelerate` | `cubic-bezier(0.3, 0, 0.8, 0.15)` | **退出**：先慢后快，像离开 |
| `Motion.PressedScale` | 0.975 | 按下缩放 |

规则：

- 退出永远比进入短（退出用 `Fast`，进入用 `Standard` 或 `Emphasized`），界面先让位、再落定。
- 同一时刻只让一个元素做大位移；其余元素只淡入淡出。
- 位移幅度不超过宽度的 1/8，是「轻推」而不是整屏滑动。
- 循环动画周期 ≥ 8 秒，幅度只有几个百分点；只允许出现在品牌底板上。

## 三、交互规范

### 页面转场（手机 / 鸿蒙，`App.kt`）

`Navigator.lastAction`（`Push` / `Pop` / `Switch`）决定转场：

| 手势 | 进入页 | 退出页 |
| --- | --- | --- |
| 前进（`push`） | 淡入 + 从右侧推入宽度 1/8 | 淡出 + 向左退 1/16 |
| 返回（`pop`） | 淡入 + 从左侧回来 1/16 | 淡出 + 向右离开 1/8 |
| 切 tab（`switchTab`） | 仅淡入（延迟 50ms） | 仅淡出 |

切 tab 不做横向位移：三个 tab 是平级关系，横向滑动会让人误以为进入了下一层。失败的手势（根页面再 `pop`）不改写方向。

### 按压反馈

`Modifier.pressScale(interactionSource)`：按下缩到 97.5%，松开用弹簧（阻尼 0.72）回弹。
`Modifier.pressableClick(shape, enabled, onClick)` 是它的标准用法：按下回弹 + 裁切 + 点击三合一，按形状裁切在前，描边随卡片一起缩放。

- 已应用：底部导航项、话题 / 标签 chip、笔记卡片、百科列表的枢纽卡 / 页面卡 / 搜索命中卡、页面详情的链接卡、引用图谱的节点行（源文件节点 `enabled = false`，不下沉）。
- 桌面端不使用：桌面已有悬停 + 按压底色（`DesktopRow` / `DesktopPrimaryButton`），再缩放会让密集列表显得抖。

### 其他交互

| 位置 | 行为 |
| --- | --- |
| 底部导航 | 选中项的文字在图标旁横向展开、未选中项的小标签纵向折叠；文字间距写在 `Text` 的 `padding(start)` 里，因为 `spacedBy` 会在收起后仍留下 6dp 空隙 |
| 分段控件（设置：主题 / 减少动态效果） | 一枚主色滑块在各段间滑动（弹簧，阻尼 0.82），文字颜色随之渐变；共用私有组件 `SlidingSegmented` |
| 笔记列表 | 卡片用 `Modifier.animateItem()`：搜索或切标签时，剩下的卡片滑到新位置 |
| 百科列表 | 页面卡、搜索命中卡同样 `animateItem()`；切知识网络 / 标签时页面卡滑到新位置 |
| 编辑 ⇄ 预览 | `AnimatedContent`：新内容淡入并从 98.5% 轻微放大，旧内容快速淡出 |
| 搜索框 | 聚焦描边与（桌面）光环都按 `Motion.Fast` 渐变；桌面光环按透明度淡入 |
| 品牌头图 | 右上柔光在 22%~32% 之间缓慢明灭，三道速度虚线轻微后掠 3dp，周期 9 秒；相位只在绘制阶段读取，只触发重绘不触发重组 |
| 桌面百科详情 | 切换文档时淡入淡出（`Crossfade`，`Motion.Fast`）。笔记详情持有编辑状态，**不**包动画 |
| 桌面设置 | 新增「减少动态效果」分段（跟随系统 / 开启 / 关闭） |

### 减少动态效果

`ui/theme/Motion.kt` 的 `LocalReducedMotion` 由 `PlumeTheme(reducedMotion = …)` 下发；`App` 按设置计算：

| `MotionPreference` | 结果 |
| --- | --- |
| `System`（默认） | 取 `systemReducedMotion()`：Android 读 `Settings.Global.ANIMATOR_DURATION_SCALE == 0`（系统关闭动画时为 true）；iOS / 桌面 / 鸿蒙为 `false` |
| `On` | 恒为 true |
| `Off` | 恒为 false |

为 true 时：

- 整页转场、编辑 ⇄ 预览：`EnterTransition.None togetherWith ExitTransition.None`（直接切换）；
- 头图呼吸停止（`rememberMotifDrift(enabled = false)`，停在最亮的一帧）；
- 按压缩放关闭（`pressScale` 目标恒为 1）；
- 分段控件滑块 `snap()` 直接落位；
- 颜色渐变保留——不产生位移，也是「点到了」的唯一视觉确认。

## 四、代码位置

| 文件 | 改动 |
| --- | --- |
| `ui/theme/Motion.kt`（新） | `Motion` 令牌、`LocalReducedMotion`、`Modifier.pressScale`、`Modifier.pressableClick` |
| `ui/theme/Theme.kt` | 浅色 / 深色色阶按 `docs/branding` §五 对齐；`PlumeTheme(reducedMotion)` |
| `settings/AppSettings.kt` | `MotionPreference` 与 `AppSettings.motion` |
| `platform/ReducedMotion*.kt`（新） | `@Composable expect fun systemReducedMotion()` 及 Android / Desktop / iOS / 鸿蒙 actual |
| `navigation/Navigator.kt` | `NavAction` 与 `Navigator.lastAction`（单测 `NavigatorTest`） |
| `App.kt` | 计算 `reducedMotion`；转场按 `lastAction` 分三套；减少动态时直接切换 |
| `ui/components/AppBottomBar.kt` | `AnimatedVisibility` 展开 / 折叠标签、按压缩放、统一令牌 |
| `ui/components/Common.kt` | `rememberMotifDrift`、头图呼吸、`TopicChip` 按压与令牌、搜索框描边令牌 |
| `ui/notes/NotesListScreen.kt` | 笔记卡片按压缩放、`animateItem()` |
| `ui/settings/SettingsScreen.kt` | `SlidingSegmented`（主题 + 减少动态效果） |
| `ui/note/NoteEditorScreen.kt` | 编辑 / 预览切换动画（尊重减少动态） |
| `ui/wiki/WikiListScreen.kt` | 卡片改用 `pressableClick`、`animateItem()` |
| `ui/wiki/WikiPageScreen.kt` / `WikiGraphScreen.kt` | 链接卡 / 节点行改用 `pressableClick` |
| `ui/desktop/DesktopKit.kt` | 行 / 按钮 / 搜索框改用令牌；搜索光环淡入淡出 |
| `ui/desktop/DesktopWorkspace.kt` | 百科详情 `Crossfade` |
| `ui/desktop/DesktopWorkspacePanes.kt` | 桌面设置新增「减少动态效果」 |

## 五、边界与未实现

- **系统开关的平台覆盖**：只有 Android 读了系统动画缩放；iOS（`UIAccessibilityIsReduceMotionEnabled`）、Windows（`SPI_GETCLIENTAREAANIMATION`）、鸿蒙需要原生桥接，尚未接入；三个平台默认 `false`，用户可在设置里手动开启。设置页不做「跟随系统」的禁用态区分。
- **不持久化**：`AppSettings` 整体仍是内存态（主题与动态偏好都是），重启回到默认；持久化属于既有计划（见 [settings-theme.md](settings-theme.md)）。
- **百科详情阅读页的子组件**：`WikiPageScreen` 内的相关页面 / 被引用列表沿用 `LinkRow`，已获得按压缩放；但 `WikiPageScreen`、`WikiLintScreen` 的卡片本身未包 `animateItem()`（它们是静态内容，没有筛选重排）。
- **`WikiOrbitScreen` 的 3D 画布**没有动效改动。
- **截图**：桌面四张（`desktop-workspace-notes.png` / `desktop-workspace-wiki.png` / `desktop-workspace-wiki-page.png` / `desktop-workspace-settings.png`）+ 一张深色（`desktop-workspace-dark.png`，深色笔记编辑态）于 2026-12-17 v5 完成后按最终样式重拍（1440×900，含暖沙侧栏 / 顶栏、暖纸台面、白卡选中与设置页「减少动态效果」分段）；手机 / 鸿蒙截图与 README 画廊仍是旧配色，待重拍。
- **验证状态（2026-12-16 v4）**：`:composeApp:compileKotlinDesktop` / `:composeApp:compileAndroidMain` BUILD SUCCESSFUL；`:composeApp:desktopTest` **31 suites / 216 tests / 0 failures**；`:composeApp:createDistributable -x downloadWix` BUILD SUCCESSFUL。解锁桌面后对打包产物做了真实点击走查：设置 → 深色 → 笔记（深色）→ 设置 → 浅色 → 笔记，浅 / 深色各屏截图正常；`onCloseRequest` 重定向与自绘顶栏的鼠标移窗 / 下拉菜单未做自动化点击验证。HarmonyOS 与 iOS 本轮未重编译。
- **验证状态（2026-12-17 修正）**：自绘顶栏拖动移窗抖动已修（`chromeDrag` 改用屏幕绝对指针锚点，不再累加 `dragAmount`）。`:composeApp:compileKotlinDesktop`、`:composeApp:createDistributable -x downloadWix` BUILD SUCCESSFUL；打包产物用 Win32 合成鼠标事件回归：水平 200px / 20 步窗口左缘每步 +10px、无回退；斜拖线性；双击顶栏最大化 / 还原、还原后续拖 1:1 正常。顶栏下拉菜单、窗口三钮、边缘缩放仍未验。

## 六、验证方式

```bash
# 需要 JDK 17 与 Gradle
./gradlew.bat :composeApp:compileKotlinDesktop :composeApp:desktopTest :androidApp:assembleDebug
cd harmony && ./gradlew.bat :shared:compileKotlinOhosArm64
```

本轮（2026-12-16）实跑结果：

| 项 | 结果 |
| --- | --- |
| `:composeApp:compileKotlinDesktop` | BUILD SUCCESSFUL（仅既有弃用告警） |
| `:composeApp:desktopTest` | 31 个测试类 / **216 tests / 0 failures**（新增 `NavigatorTest` 3 例：push/pop 方向、失败 pop 不改方向、switchTab 归属） |
| `:androidApp:assembleDebug` | BUILD SUCCESSFUL |
| `harmony/:shared:compileKotlinOhosArm64` | BUILD SUCCESSFUL（无 `e:` 错误） |
| `:composeApp:createDistributable -x downloadWix` | BUILD SUCCESSFUL；用 `.tools/final-shot.ps1`（`PLUME_START=notes/wiki/page/settings` + `PrintWindow`）重拍四张 1440×900 截图 |
| 交互级走查（下方 1–9） | ⏸ 未做：桌面被锁屏，预览屏只能静态抓帧 |
| 2026-12-17 移窗回归 | ✅ 合成鼠标拖动 1:1 跟手无抖动；双击最大化 / 还原通过（详见「验证状态（2026-12-17 修正）」） |

走查清单（真机或桌面预览）：

1. 笔记页：点卡片有下沉回弹；搜索 / 切标签时卡片滑动重排。
2. 百科页：页面卡切换网络 / 标签时滑动重排；点页面卡有下沉；源文件节点在下拉后不下沉。
3. 底部导航：切 tab 时文字展开 / 折叠顺滑，页面只淡入淡出。
4. 笔记 → 编辑页向右推入，返回从左侧回来。
5. 设置 → 主题：滑块滑动；「减少动态效果」设为「开启」后：转场直接切换、头图静止、卡片按下不再缩放、主题滑块直接落位。
6. 编辑 ⇄ 预览：淡入 + 轻微放大，无闪白。
7. 浅色 / 深色切换：浅色是暖纸（画布 `#EFEAE1`、纸面 `#FFFEFB`），深色是墨棕（底 `#121110`、纸面 `#1D1B18`、主色 `#A9B1FF`），卡片与画布层级仍清晰；桌面侧栏 / 顶栏随主题：浅色 = 画布 `#EFEAE1`，深色 = `#141311` / `#171614`。
8. 桌面：百科切文档淡入淡出；笔记编辑器切文档无闪动、未保存内容不丢。
9. Android：系统「移除动画」后默认即进入减少动态状态。

# 品牌：羽记 · Plume

> 团队：**ASD**（Advanced Software Development）。包名与 Bundle ID 统一为 `com.asd.*`。

## 一、命名

| 语言 | 名称 | 说明 |
| --- | --- | --- |
| 中文 | **羽记** | 「羽」呼应 ASD 的翅膀 logo，「记」直白点出这是笔记；两个字，好读好记，输入法一次就能打出来 |
| 英文 | **Plume** | 羽毛，同时也是「笔」的意思（quill / plume of a pen）；一个词、五个字母，没有生僻发音 |

中文名负责「一眼知道是笔记」，英文名负责「品牌与气质」，两者共享同一个意象：**羽毛 = 翅膀 = 笔**。

### 为什么是它

候选清单与取舍：

| 候选 | 优点 | 落选原因 |
| --- | --- | --- |
| 羽记 / Plume | 中文直白、英文一语双关（羽毛 + 笔）、与 ASD 翅膀天然贴合 | ——（采用） |
| 墨翼 / Inkwing | 「墨」书写感强，「翼」贴 logo | 三字英文名偏长，中文「墨翼」略文气，不如「羽记」直白 |
| 翎记 / Quill | quill 就是羽毛笔 | 「翎」字生僻，手写/输入都容易错 |
| 纸鸢 / Kite | 会飞，轻 | 「纸鸢」= 风筝，与「记笔记」无直接联想 |
| 一页 / Onepage | 极简 | 与多家同类产品重名，检索不友好 |

命名规则（供后续子品牌参考）：中文两字以内、第二字尽量是「记 / 页 / 卷 / 笺」这类语义锚点；英文单词一个、不超过 7 个字母、能在 App Store 搜索里有辨识度。

## 二、包名与标识

| 项 | 值 |
| --- | --- |
| Kotlin 包 / namespace | `com.asd.plume` |
| Android applicationId | `com.asd.plume` |
| Android 壳模块 namespace | `com.asd.plume.android` |
| iOS Bundle ID | `com.asd.plume` |
| HarmonyOS bundleName | `com.asd.plume.app`（鸿蒙要求至少三段） |
| 桌面主类 | `com.asd.plume.MainKt` |
| SQLDelight 数据库类 / 包 | `PlumeDb` / `com.asd.plume.db` |
| 主题 Composable | `PlumeTheme` |

> **仓库名说明**：GitHub 仓库目前仍叫 `PersonalWiki`（建仓时的项目名），代码里已经不再出现这个名字；
> 开源前可在 GitHub 设置里把仓库改名为 `Plume`（旧地址会 302 到新地址），这一步不影响代码与构建。

### 统一更名记录（羽记 · Plume 之前叫 PersonalWiki）

项目早期的工作名是 `PersonalWiki`，代码、资源与文档已全部改为 `Plume` / `羽记`，包括：

| 位置 | 旧 | 新 |
| --- | --- | --- |
| Kotlin 包 / namespace | `com.personalwiki` | `com.asd.plume` |
| 应用名（Android `app_name` / 鸿蒙中文名 / iOS 显示名） | PersonalWiki | 羽记（英文 Plume） |
| 桌面窗口标题 | PersonalWiki | 羽记 · 本地优先的个人知识库 |
| SQLDelight 数据库类 | `PersonalWikiDb` | `PlumeDb` |
| 数据库文件 | `personalwiki.db` | `plume.db`（桌面 `%APPDATA%\ASD\Plume\plume.db`） |
| 主题 Composable | `PersonalWikiTheme` | `PlumeTheme` |
| 启动环境变量 | `PERSONALWIKI_START` | `PLUME_START` |

改名时一次性搬迁了 8 个 Kotlin 源集目录、SQLDelight `.sq` 目录以及 Android / HarmonyOS / iOS 的清单与工程文件，
脚本见 `.tools/rename.js`（一次性，未入库）。旧数据目录 `~/.plume` 与旧库文件名在桌面首次启动时自动迁移，见
[windows-desktop.md](../features/windows-desktop.md)。

## 三、图标

![应用图标](app-icon.png)

设计：**折纸飞机 + 一张小页纸 + 两道速度虚线**，底色是浅蓝到淡青的竖向渐变（`#E9F0FF → #CEE0FF`），斜向一条柔光带。

- 语义：纸飞机 = 把笔记「送出去」、也是 ASD 翅膀的轻盈版；左下小页 = 笔记本体；虚线 = 动势；浅蓝纸感 = 克制、不打扰。
- 小尺寸可读性：≤72px 时自动省略小页与虚线，只保留纸飞机剪影，48dp（mdpi）下仍是一眼能认出的「飞机」。
- 生成方式：`.tools/make-icon.js`（纯 Node + zlib，自写 PNG 编码，4×4 超采样抗锯齿），一次产出：

| 目标 | 文件 |
| --- | --- |
| 主图 / 商店素材 | `docs/branding/app-icon.png`（1024）与 `app-icon-48.png` |
| Android 5 档密度 | `androidApp/src/main/res/mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher(_round).png` |
| 鸿蒙分层图标 | `harmonyApp/{AppScope,entry}/resources/base/media/{background,foreground}.png` + `startIcon.png` |
| 桌面窗口 | `composeApp/src/desktopMain/resources/icon.png`（256） |

### 改色 / 改形状

配色集中在脚本顶部的 `C` 调色板（`bgTop/bgBottom/planeMain/planeLight/planeDark/paper`）；纸飞机三个面的顶点、小页纸位置与虚线在 `markAt` 里，背景光带在 `bgAt` 里。改完直接 `node .tools/make-icon.js` 全量重出。

### 备选方案（2026-11-26 追加）

除正式图标外，另出两版备选，均为同一套生成器（`.tools/make-icon-variants.js`）产出，1024 / 192 / 48 三档：

| 方案 | 预览 | 设计语汇 | 适合 |
| --- | --- | --- | --- |
| **A · 羽翼纸页** | [alternatives/app-icon-A.png](alternatives/app-icon-A.png) | 一页纸 + 收拢的羽毛，深靛→青渐变 | 温和、稳重，最贴「笔记」 |
| **B · 电路翅膀** | [alternatives/app-icon-B.png](alternatives/app-icon-B.png) | 深空底 + 极淡电路网格；页面为细描边，两侧三条阶梯走线带辉光与端点节点 | 最强的科技感，适合强调「知识网络」 |
| **C · 纸飞机**（当前正式） | [app-icon.png](app-icon.png) | 浅蓝底 + 三面折纸飞机 + 左下小页 + 速度虚线 | 轻快、年轻，商店列表里辨识度高 |
| **D · 字母徽标 ASD** | [alternatives/app-icon-D.png](alternatives/app-icon-D.png) | 左侧「D」是翅膀的简笔画（竖背＝翅根、大弧＝翼面），碗里一条「S」曲线；右侧「A」是三笔画的字母，内部留白＋一条浅折痕暗示折纸；两者共用同一套圆头笔画 | 团队感最强，把 ASD 三个字母都收进图形里 |

三者在 48dp 下的并排对比：[alternatives/compare-48.png](alternatives/compare-48.png)（左＝A，中＝B，右＝C）。

### D 方案的构成说明

- **D 即翅膀**：竖线是翅根，半圆是翼面轮廓——只用一个字母的笔画就把「翅膀」画出来；碗里的青色 **S** 是第二笔。
- **A 即纸飞机**：三条圆头笔画构成 A 的两条腿和横梁；内部填白像一张折起来的纸，apex 到横梁中点的一条浅色折痕暗示纸飞机的中缝。
- 字母顺序读作 **D(S) A**：S 嵌在 D 的碗里，A 立在右侧，合起来即 **ASD**；底色沿用 C 的浅蓝，保持「纸」的质感。

切换正式图标：把 `docs/branding/alternatives/app-icon-<X>.png` 覆盖 `docs/branding/app-icon.png`，再按上表重出各平台尺寸（或直接把对应脚本的 `sampleX` 设为默认渲染器）。

## 四、应用内品牌露出

- 笔记页头图标题：**羽记**（副标题「笔记与百科放在一处：记录、引用、再连成网。」）
- 设置页品牌卡：图标 + 羽记 + 「本地优先的个人知识库」
- 桌面窗口标题、Android launcher label、鸿蒙应用名：羽记
- 关于页不展示版本号等工程信息（按用户要求移除，见 `docs/features/settings-theme.md`）

## 五、应用配色（界面色板）

界面不另起一套颜色：设计令牌直接引用图标调色板（`Theme.kt` 的 `Brand` 对象），数值与第三节的 `C` 一一对应。

| 图标元素 | 值 | 界面里的角色 |
| --- | --- | --- |
| `planeDark` | `#2B309E` | 头图 / 品牌卡渐变起点；深色主题的 `primaryContainer` |
| `planeMain` | `#434CD6` | 浅色主题主色（按钮、选中、链接、图标）；iOS 强调色 |
| `planeLight` | `#7C89FF` | 高亮与渐变收尾；深色主题主色 |
| `bgTop` | `#E9F0FF` | 图标底纸色；用于头图柔光 / 品牌渐变（2026-12-16 前也曾是浅色主题容器色，v4 起不再用于界面台面） |
| `bgBottom` | `#CEE0FF` | 图标底纸色渐变收尾；头图同源（不再用于界面容器） |
| `paper` | `#FFFFFF` | 图标页纸；界面 v4 纸面为暖白 `#FFFEFB` |

派生规则：

- **浅色（2026-12-16 v4 起：暖纸；2026-12-17 v5 统一）**：台面不再用图标底纸的浅蓝做整屏底色，改为暖纸中性色阶：画布 `#EFEAE1`、纸面 `#FFFEFB`、容器 `#F7F3EB / #F2EEE6 / #EAE4D8 / #E3DCD0`、描边 `#E3DCCF`，文字 `#1D1B17` / `#6B6457`；桌面侧栏与自绘顶栏自 v5 起也取画布同色 `#EFEAE1`（深色主题下为 `#141311` / `#171614`），整窗只有一族暖色。图标蓝 `#434CD6` 只留给主按钮、链接、焦点、选中指示与品牌标。
- **深色（墨棕）**：底 `#121110`，纸面 `#1D1B18`，容器 `#161513 / #211F1B / #282520 / #322E27`，主色 `#A9B1FF`，文字 `#EEE9DF` / `#A9A193`。
- 图标与外链配图仍用原浅蓝系统；界面内不再以「底纸浅蓝」作为大面积底色。
- **辅色与强调色不再用青绿 / 赭**：secondary 取长春花加深（`#5A64DD`）、tertiary 取底纸色相的饱和蓝（`#2563EB`），都仍在图标的蓝色家族里。
- **唯一例外**：体检「提醒」的琥珀（浅 `#B4611E` / 深 `#F3B27A`），作为状态色放在 `PlumePalette.warn`，不占 colorScheme 的 tertiary。
- **头图纹样**：右上柔光、两道斜向柔光带、右下三道速度虚线，对应图标背景光带与纸飞机尾迹。

改图标配色时同步改 `Theme.kt` 的 `Brand`；两处不一致时以图标为准。界面色阶的演变（蓝染 → 暖纸）见 [ui-polish.md](../features/ui-polish.md)。完整令牌与组件说明见 [ui-design-system.md](../features/ui-design-system.md)。

## 六、待办

- iOS 侧 `CFBundleDisplayName` 已改为「羽记」，但 `.app` 产物名与 Xcode scheme 仍是 `PersonalWiki`/`Plume` 混合，第一次在 macOS 上打开工程时统一一次。
- 应用商店素材（截图、宣传图）尚未制作，需要时按 `app-icon.png` 的配色扩一套。

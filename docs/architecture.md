# 总体架构

羽记（Plume）是 Kotlin Multiplatform + Compose Multiplatform 的个人知识管理 App：一份 `commonMain` 代码同时驱动
Android、iOS、Desktop 与 HarmonyOS，各平台只保留宿主导入与驱动实现。

> 本文只讲**总体架构**（分层、模块、数据层、构建矩阵）。
> 单个特性的行为与代码设计见 [features/](features/README.md)：框架与导航 / 笔记 / 持久化 / 设置与主题 / 平台接入。

## 1. 分层

```
┌──────────────────────────────────────────────────────────┐
│ ui/          Compose 界面：notes / note 编辑 / settings / wiki  │
│   theme/     设计令牌：颜色 / 字体 / 圆角 / 间距            │
│   components/ 公共组件与 Canvas 自绘图标                    │
│ navigation/  Screen 密封接口 + Navigator（手写返回栈）      │
│ di/          AppContainer：仓库与设置的唯一装配点           │
│ domain/      Note、Topic、NoteRepository、TopicRepository 接口（纯 Kotlin）│
│ wiki/        维基层：脚注/跨链解析、引用图、lint、搜索（不含 UI） │
│ markdown/    轻量 Markdown 解析（块级 + 行内）与插入片段计算   │
│ image/       ImageStore 契约、image:// 引用规则、导入服务      │
│ data/        仓库实现 + 示例数据                            │
│ platform/    expect：platformName / nowMillis；ShareService / AccountService 能力接口 │
│ settings/    AppSettings：主题模式等偏好（StateFlow）        │
└──────────────────────────────────────────────────────────┘
```

**UI 表现层**有两套东西：`ui/theme`（`AppLightColors` / `AppDarkColors`、`AppTypography`、`AppShapes`、间距与圆角令牌）
与 `ui/components`（`HeroHeader`、`PillSearchField`、`TagPill`、`AppBadge`、`EmptyState`、`AppIcon` 等）。
屏幕只消费令牌与组件，不写死颜色/字号；图标用 `Canvas` 手绘（CMP 1.12.2 无 `material-icons-extended`）。
详见 [features/ui-design-system.md](features/ui-design-system.md)。

**平台能力层**（`platform/`）把「系统分享」「账号」这类平台专属能力收成接口：`ShareService` / `AccountService`。
Android/iOS/Desktop 目前是空实现（`NoopShareService` / `UnavailableAccountService`），鸿蒙由 ArkTS 侧调用
Share Kit / Account Kit，Kotlin 通过 `@CName` + napi 回调桥接，见
[features/harmony-system-integration.md](features/harmony-system-integration.md)。

**存储引擎按平台分开**：Android / iOS / Desktop 用 SQLDelight（同一份 `PlumeDb` schema），
鸿蒙因为 SQLDelight 没有 ohos 产物，改用应用沙箱里的记录文件（`OhosStorage` + 四个 `File*Repository`），
接口层完全一致，见 [features/harmony-persistence.md](features/harmony-persistence.md)。

**Markdown 与图片**：`markdown/` 是纯解析层（`MdBlock` / `MdInline`，无 Compose 依赖），
`ui/wiki/MarkdownBody.kt` 只做「解析结果 → Compose 组件」的映射；图片存储抽象成 `image/ImageStore`
（`save / load / delete / exists` + `isSupported`），`expect rememberImageStore()` / `rememberImagePicker(...)`
由四端 `actual` 落地（Desktop 文件对话框、Android SAF、iOS / 鸿蒙诚实提示），正文只存 `![alt](image://<id>)`，
图片字节落在应用数据目录。分层与平台矩阵见 [features/markdown-editor.md](features/markdown-editor.md)。

依赖方向自上而下，`domain` 不依赖任何平台类型；`platform` 的 `expect` 由 `androidMain` / `iosMain` / `desktopMain` /
`ohosMain`（鸿蒙独立构建内）各自 `actual`。

## 2. 模块拓扑

| 模块 | 角色 | 产物 |
| --- | --- | --- |
| `composeApp` | KMP 共享模块（UI + 业务 + 数据层） | Android AAR、iOS 静态 framework `ComposeApp`、JVM 库 |
| `androidApp` | Android 应用壳（AGP 9 起 `com.android.application` 不能与 KMP 插件共存） | `androidApp-debug.apk` |
| `iosApp` | Xcode 壳工程（SwiftUI + `ComposeView`） | `Plume.app` |
| `harmony/shared` | 鸿蒙独立 Gradle 构建，`kotlin.srcDir` 指向 `composeApp/src/commonMain/kotlin` | `libkn.so`（ohosArm64 / ohosX64） |
| `harmonyApp` | DevEco 工程：ArkTS 页面 + NAPI 桥 + CMake 链接 `libkn.so` | `entry-default-unsigned.hap` |

**为什么鸿蒙要独立构建**：主流是 Kotlin 2.4.21 / CMP 1.12.2 / AGP 9.5.1，而 CPF-KMP-CMP fork 是 Kotlin 2.2.21 / CMP 1.9.2；
一个 Gradle 构建只能有一个 Kotlin 插件版本，因此鸿蒙侧用 `harmony/` 第二套构建复用同一份 `commonMain` 源码，而不是复制代码。

## 3. 数据层

```
NoteRepository（interface，commonMain/domain）
 ├── InMemoryNoteRepository   内存实现：Compose 预览、鸿蒙构建（SQLDelight 暂无 ohos 产物）
 └── SqlDelightNoteRepository 持久化实现：sqliteMain，由三平台驱动工厂注入

WikiRepository（interface，commonMain/wiki）
 ├── InMemoryWikiRepository      内存实现：预览与鸿蒙
 └── SqlDelightWikiRepository    持久化实现：sqliteMain（wiki_page / wiki_source / wiki_edge）

TopicRepository（interface，commonMain/domain）
 ├── InMemoryTopicRepository      内存实现：预览与鸿蒙（初始 SampleTopics）
 └── SqlDelightTopicRepository    持久化实现：sqliteMain（topic.last_used_at）
```

- **笔记 schema**：`composeApp/src/sqliteMain/sqldelight/com/asd/plume/db/Note.sq`，表 `note(id, title, content, updated_at, tags)`，
  `tags` 以换行分隔存单列（标签本身不含换行），免去关联表。
- **网络 schema**：同目录 `Topic.sq`，表 `topic(id, name, description, created_at, last_used_at)` + `topic_name` 唯一索引；
  `selectAll` 按 `created_at ASC`，`insertOrReplace` 不写 `last_used_at`（首插为 0），
  `markUsed` / `rename` 都是 `UPDATE`——改名不能把最近使用时间重置。鸿蒙侧对应 `OhosRepositories.kt` 的
  `FileTopicRepository`，每行 5 列并兼容旧 3/4 列记录。
- **维基 schema**：同目录 `Wiki.sq`。参考实现 llmwiki 的 `documents` + `document_references` 在移动端拆成
  `wiki_page`（页面 markdown + frontmatter 摘要，`path` 主键）、`wiki_source`（源文件正文 + 批注文本，`filename` 唯一）、
  `wiki_edge`（`source_id, target_id, ref_type, page_no` 复合主键，由页面正文解析出的引用/跨链边）。
  边的生成是纯函数 `WikiGraphBuilder.build(pages, sources)`：**每次写入后全量重算再落库**，因此不存在增量维护导致的脏边。
- **生成代码**：SQLDelight Gradle 插件把 `.sq` 编译成 `PlumeDb` 接口，落在 **commonMain 的生成目录**（插件只支持顶层源集），
  所以 `commonMain` 依赖 `app.cash.sqldelight:runtime`；实现类仍在 `sqliteMain`，因此鸿蒙构建（只收 `src/commonMain/kotlin` 源文件）不受影响。
- **为什么实现放 `sqliteMain`**：SQLDelight 没有 `ohos` 产物，一旦实现进 `commonMain`，鸿蒙构建会因缺依赖而失败；
  单独源集让 Android / iOS / Desktop 三方共享实现，鸿蒙继续用内存实现，边界清晰。
- **驱动与落点**：

| 平台 | 驱动 | 数据库位置 | 工厂 |
| --- | --- | --- | --- |
| Android | `AndroidSqliteDriver` | 应用私有目录 `plume.db` | `createAndroidAppContainer(context)` |
| iOS | `NativeSqliteDriver` | 应用沙盒（Documents） | `createIosAppContainer()` |
| Desktop | `JdbcSqliteDriver` | Windows `%APPDATA%\ASD\Plume\plume.db`；macOS `~/Library/Application Support/Plume/plume.db`；Linux `$XDG_DATA_HOME/plume/plume.db`（老库 `~/.plume` 首次启动自动迁移） | `createDesktopShellContainer()`（内部 `createDesktopAppContainer()`）；容器可 `close()`，「退出」时先关库、再放单实例锁 |
| HarmonyOS | 无（内存） | — | `InMemoryNoteRepository` / `InMemoryWikiRepository`（`AppContainer` 默认值） |

- 三个平台的容器工厂各自只建**一个** `SqlDriver`，笔记 / 维基 / 网络三个仓库共用；
  `DefaultAppContainer(noteRepository, wikiRepository, topicRepository, settings, shareService, accountService)` 全部参数可注入（默认内存实现）。

- **首启动与迁移**：仓库构造时若表为空则灌入 `SampleNotes` / `SampleWiki` / `SampleTopics`。Desktop 在建驱动**之前**判断库文件是否存在，
  只有新库才 `PlumeDb.Schema.create`；随后三端容器都调用 `SchemaUpgrade.ensure(driver)` 幂等兜底——
  `CREATE TABLE IF NOT EXISTS`（`topic` / `wiki_page` / `wiki_source` / `wiki_edge`）+
  用 `PRAGMA table_info` 判存在后 `ALTER TABLE` 补列（`note.topic_id`、`wiki_page.topic_id`、`topic.description`、`topic.last_used_at`），
  保证老库升级不丢数据。正式方案应换成 SQLDelight `.sqm` 迁移文件（`user_version`）。
- **对外数据流**：`observeNotes()` / `observePages()` / `observeGraph()` / `observeTopics()` 由 `MutableStateFlow` 缓存，每次写操作后重查全表推送；UI 只依赖 Flow。
  「最近使用的网络」是表现层派生值：`recentNetworks(topics, docPages, limit = 3)` 取
  `max(Topic.lastUsedAt, 该网络下页面最大 updatedAt)` 降序、平局按 `createdAt` 倒序；`markUsed` 由选网络 / 新建网络 / 进 3D / 详情页归属触发。

## 4. 装配与导航

- `AppContainer`：`noteRepository` + `wikiRepository` + `topicRepository` + `settings`（+ 平台能力 `shareService` / `accountService`）等长生命周期对象；`DefaultAppContainer(...)` 允许注入，
  平台入口（`MainActivity` / `MainViewController` / `main.kt`）传入带持久化的容器；`rememberAppContainer()` 默认给内存实现，供预览与鸿蒙使用。
- `Navigator`：`sealed interface Screen { Notes / Settings / NoteEditor(noteId?) / Wiki / WikiPage(path) / WikiGraph / WikiLint / WikiOrbit(topicId?) }` +
  `mutableStateListOf` 返回栈，提供 `current / canGoBack / push / pop / switchTab`；`Screen.tab()` 把嵌套页归到所属 Tab，`App` 里用 `BackHandler` 接系统返回。`Navigator.lastAction`（`Push / Pop / Switch`）记录最近一次动作，供 `App` 的 `AnimatedContent` 选转场方向；失败 pop / 空栈返回不改写方向。
- 主题与动效：`AppSettings.themeMode`（`System / Light / Dark`）与 `AppSettings.motion`（`MotionPreference`：`System / On / Off`）→ `PlumeTheme(darkTheme, reducedMotion)`，切换即时生效；色板取自应用图标（`Brand` 五色 + `PlumePalette` 语义色）；系统栏配色由 `SystemBarsEffect(darkTheme)`（expect/actual）同步到宿主窗口。转场方向按 `lastAction`（Push 右入 / Pop 左回 / Switch 仅淡入），令牌集中在 `ui/theme/Motion.kt`（Fast 140 / Standard 220 / Emphasized 320），`LocalReducedMotion` 为真时全部退化为瞬时；详见 [features/ui-polish.md](features/ui-polish.md)。
- **知识网络 vs 标签**：`Topic` 是「一个知识网络」（一个图谱空间），`WikiPage.topicId` 表示所属网络；文档的多重归类用 `tags`（百科页来自 frontmatter，笔记来自编辑页输入）。笔记不再持有 `topicId`。
- **3D 视图**：`WikiOrbitScreen` 用 Compose Canvas 手写旋转/透视管线（`Vec3` + `rotate` + `perspective`），节点布在立方体 26 个壳点上，纯表现层、不依赖 3D 引擎。
- **桌面外壳（Windows，`desktopMain/kotlin/com/asd/plume/shell/`）**：入口 `main.kt` 先解析命令行（`DesktopArgs`）、再抢单实例（`SingleInstance`：数据目录 `instance.lock` 的 `FileLock` + `127.0.0.1` 随机端口的 TCP 控制通道 + `instance.json`），
  然后建 `createDesktopShellContainer()`，把 UI 的生命周期交给 `DesktopShell`（托盘 `TrayController` + `platform/DesktopTray.kt`、
  关闭策略 `ClosePolicy`、几何 `WindowGeometry` + `DesktopPrefs`、拖拽 `DropFiles`、`.md` 导入 `MarkdownImport`、关联 `FileAssociationRegistrar`、
  协议 `ControlProtocol`、关闭对话框 `CloseRequestDialog`）。外壳 → 共享 UI 的唯一通道是 `ShellBridge`（`DraftRequests` 投递草稿、`Notices` 投递提示），
  托盘菜单复用 `AppCommands`，所以 `commonMain` 只有 `expect val isDesktopPlatform` 一处新增。
- **桌面三栏工作区**：`commonMain/ui/desktop/`（`DesktopWorkspace` + `DesktopWorkspacePanes` + `DesktopNoteEditor`）在 `isDesktopPlatform` 时**整体替换** Navigator，
  呈现「左导航 228dp / 中列表 344dp / 右详情自适应 / 信息栏 272dp（可开关）」；手机端仍走 `Screen` + `Navigator` + 底部 Tab，两条路径共用仓储与 `AppCommands`。
  草稿通道复用 `DraftRequests`（replay=1），`App` 在桌面分支直接 return，避免双重消费。
- **线程模型（桌面）**：AWT / Compose 主线程（EDT）只做 UI 与窗口状态；`SingleInstance` 的 accept 线程只解析请求，窗口动作统一交回 EDT 执行；
  文件读取与 `reg.exe` / `reg export` 在调用线程同步执行但都有超时（单文件 8 MB 上限，`reg` 8 s、`ie4uinit` 3 s）；`quitApp()` 用 `AtomicBoolean` 守门，只会执行一次。

## 5. 构建矩阵

| 任务 | 作用 | 备注 |
| --- | --- | --- |
| `:androidApp:assembleDebug` | Android APK | 依赖 `:composeApp` 的 AAR |
| `:composeApp:desktopTest` | 共享单测与桌面外壳单测（JVM） | 共享部分：导航方向 3 / 内存笔记 4 / SQLDelight 笔记 5 / 维基 32 / 时间格式 5 / Markdown 解析 10 / 图片引用 11 / 编辑插入 7 / ImageStore 契约 7 / 桌面图片仓库 7 / 桌面全链路 1；外壳部分：`desktopTest/kotlin/com/asd/plume/shell/` 下 10 个测试类（几何、单实例协议、参数、关联、导入、拖拽、关闭策略）；各测试类清单见 [features/windows-desktop-shell.md](features/windows-desktop-shell.md) 第 9.1 节。2026-12-16 `--rerun` 全量 **31 个测试类 / 216 tests / 0 failures**（新增 `NavigatorTest` 3 例） |
| `:composeApp:run` | 桌面窗口 | 480x820 |
| `harmony/:shared:compileKotlinOhosArm64` | 鸿蒙源码编译 | fork 工具链，无需额外 NDK |
| `harmony/:shared:linkDebugSharedOhosArm64` | 链接 `libkn.so` | 首次会下载 `kotlin-native-prebuilt` |
| `harmony/:shared:publishDebugBinariesToHarmonyApp` | 产物拷进 `harmonyApp` | `entry/libs/<abi>/` + `cpp/include/<abi>/` |
| `hvigorw assembleHap` | 鸿蒙 HAP | 需 DevEco SDK，见 README |

## 6. 已知约束

- AGP 9 不允许 `com.android.application` 与 KMP 插件同模块 → `androidApp` 空壳 + `com.android.kotlin.multiplatform.library` 库模块。
- compileSdk / targetSdk = 37（androidx.compose 1.12.x 要求 AGP 9.1+ / compileSdk 37）。
- CMP 1.12.x 无 `iosX64` 产物 → 只保留 `iosArm64` / `iosSimulatorArm64`。
- 鸿蒙 fork 基于 Kotlin 2.2.21 / CMP 1.9.2，与主线版本不同步，升级需成对处理。
- 鸿蒙模拟器对未签名 HAP 不校验，真机/分发仍需 DevEco 自动签名。
- Markdown 是手写的轻量解析（非 CommonMark）：支持标题 / 列表 / 引用 / 代码块 / 表格 / 任务列表 / 图片 / 基础行内样式，
  嵌套列表、HTML、表格对齐等未实现；`#` 与 `##` 都渲染成同一级标题（页面标题由 UI 提供）。
- 图片仓库 iOS / 鸿蒙是 `UnsupportedImageStore`（只显示占位文案，不落盘也不选图）；删除笔记不清理图片文件，孤儿图片留给后续任务。

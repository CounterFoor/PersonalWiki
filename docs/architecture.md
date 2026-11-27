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
│ domain/      Note、NoteRepository 接口（纯 Kotlin，无平台）  │
│ wiki/        维基层：markdown/脚注/跨链解析、引用图、lint、搜索 │
│ data/        仓库实现 + 示例数据                            │
│ platform/    expect：platformName / nowMillis；ShareService / AccountService 能力接口 │
│ domain/      Note、Topic、NoteRepository、TopicRepository 接口 │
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
```

- **笔记 schema**：`composeApp/src/sqliteMain/sqldelight/com/asd/plume/db/Note.sq`，表 `note(id, title, content, updated_at, tags)`，
  `tags` 以换行分隔存单列（标签本身不含换行），免去关联表。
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
| Desktop | `JdbcSqliteDriver` | `~/.plume/plume.db` | `createDesktopAppContainer()` |
| HarmonyOS | 无（内存） | — | `InMemoryNoteRepository` / `InMemoryWikiRepository`（`AppContainer` 默认值） |

- 三个平台的容器工厂各自只建**一个** `SqlDriver`，笔记仓库与维基仓库共用；`DefaultAppContainer(noteRepository, wikiRepository, settings)` 允许注入。

- **首启动与迁移**：仓库构造时若表为空则灌入 `SampleNotes` / `SampleWiki`；Desktop 侧在创建驱动**之前**判断文件是否存在，只有新库才 `Schema.create`，
  老库用 `DesktopSchemaUpgrade.ensureWikiTables` 幂等补建 wiki 三张表（正式方案应换成 `.sqm` 迁移文件）。
- **对外数据流**：`observeNotes()` / `observePages()` / `observeGraph()` 由 `MutableStateFlow` 缓存，每次写操作后重查全表推送；UI 只依赖 Flow。

## 4. 装配与导航

- `AppContainer`：`noteRepository` + `wikiRepository` + `topicRepository` + `settings`（+ 平台能力 `shareService` / `accountService`）等长生命周期对象；`DefaultAppContainer(...)` 允许注入，
  平台入口（`MainActivity` / `MainViewController` / `main.kt`）传入带持久化的容器；`rememberAppContainer()` 默认给内存实现，供预览与鸿蒙使用。
- `Navigator`：`sealed interface Screen { Notes / Settings / NoteEditor(noteId?) / Wiki / WikiPage(path) / WikiGraph / WikiLint / WikiOrbit(topicId?) }` +
  `mutableStateListOf` 返回栈，提供 `current / canGoBack / push / pop / switchTab`；`Screen.tab()` 把嵌套页归到所属 Tab，`App` 里用 `BackHandler` 接系统返回。
- 主题：`AppSettings.themeMode`（`System / Light / Dark`）→ `PlumeTheme(darkTheme)`，切换即时生效；系统栏配色由 `SystemBarsEffect(darkTheme)`（expect/actual）同步到宿主窗口。
- **知识网络 vs 标签**：`Topic` 是「一个知识网络」（一个图谱空间），`WikiPage.topicId` 表示所属网络；文档的多重归类用 `tags`（百科页来自 frontmatter，笔记来自编辑页输入）。笔记不再持有 `topicId`。
- **3D 视图**：`WikiOrbitScreen` 用 Compose Canvas 手写旋转/透视管线（`Vec3` + `rotate` + `perspective`），节点布在立方体 26 个壳点上，纯表现层、不依赖 3D 引擎。

## 5. 构建矩阵

| 任务 | 作用 | 备注 |
| --- | --- | --- |
| `:androidApp:assembleDebug` | Android APK | 依赖 `:composeApp` 的 AAR |
| `:composeApp:desktopTest` | 共享单测（JVM） | 46 个用例（内存笔记 4 / SQLDelight 笔记 5 / 维基 32 / 时间格式 5） |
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

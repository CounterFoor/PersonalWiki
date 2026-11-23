# 总体架构

PersonalWiki 是 Kotlin Multiplatform + Compose Multiplatform 的个人知识管理 App：一份 `commonMain` 代码同时驱动
Android、iOS、Desktop 与 HarmonyOS，各平台只保留宿主导入与驱动实现。

> 本文只讲**总体架构**（分层、模块、数据层、构建矩阵）。
> 单个特性的行为与代码设计见 [features/](features/README.md)：框架与导航 / 笔记 / 持久化 / 设置与主题 / 平台接入。

## 1. 分层

```
┌──────────────────────────────────────────────────────────┐
│ ui/          Compose 界面：notes 列表 / note 编辑 / settings │
│ navigation/  Screen 密封接口 + Navigator（手写返回栈）      │
│ di/          AppContainer：仓库与设置的唯一装配点           │
│ domain/      Note、NoteRepository 接口（纯 Kotlin，无平台）  │
│ data/        仓库实现 + 示例数据                            │
│ platform/    expect：platformName / nowMillis               │
│ settings/    AppSettings：主题模式等偏好（StateFlow）        │
└──────────────────────────────────────────────────────────┘
```

依赖方向自上而下，`domain` 不依赖任何平台类型；`platform` 的 `expect` 由 `androidMain` / `iosMain` / `desktopMain` /
`ohosMain`（鸿蒙独立构建内）各自 `actual`。

## 2. 模块拓扑

| 模块 | 角色 | 产物 |
| --- | --- | --- |
| `composeApp` | KMP 共享模块（UI + 业务 + 数据层） | Android AAR、iOS 静态 framework `ComposeApp`、JVM 库 |
| `androidApp` | Android 应用壳（AGP 9 起 `com.android.application` 不能与 KMP 插件共存） | `androidApp-debug.apk` |
| `iosApp` | Xcode 壳工程（SwiftUI + `ComposeView`） | `PersonalWiki.app` |
| `harmony/shared` | 鸿蒙独立 Gradle 构建，`kotlin.srcDir` 指向 `composeApp/src/commonMain/kotlin` | `libkn.so`（ohosArm64 / ohosX64） |
| `harmonyApp` | DevEco 工程：ArkTS 页面 + NAPI 桥 + CMake 链接 `libkn.so` | `entry-default-unsigned.hap` |

**为什么鸿蒙要独立构建**：主流是 Kotlin 2.4.21 / CMP 1.12.2 / AGP 9.5.1，而 CPF-KMP-CMP fork 是 Kotlin 2.2.21 / CMP 1.9.2；
一个 Gradle 构建只能有一个 Kotlin 插件版本，因此鸿蒙侧用 `harmony/` 第二套构建复用同一份 `commonMain` 源码，而不是复制代码。

## 3. 数据层

```
NoteRepository（interface，commonMain/domain）
 ├── InMemoryNoteRepository   内存实现：Compose 预览、鸿蒙构建（SQLDelight 暂无 ohos 产物）
 └── SqlDelightNoteRepository 持久化实现：sqliteMain，由三平台驱动工厂注入
```

- **schema**：`composeApp/src/sqliteMain/sqldelight/com/personalwiki/db/Note.sq`，表 `note(id, title, content, updated_at, tags)`，
  `tags` 以换行分隔存单列（标签本身不含换行），免去关联表。
- **生成代码**：SQLDelight Gradle 插件把 `.sq` 编译成 `PersonalWikiDb` 接口，落在 **commonMain 的生成目录**（插件只支持顶层源集），
  所以 `commonMain` 依赖 `app.cash.sqldelight:runtime`；实现类仍在 `sqliteMain`，因此鸿蒙构建（只收 `src/commonMain/kotlin` 源文件）不受影响。
- **为什么实现放 `sqliteMain`**：SQLDelight 没有 `ohos` 产物，一旦实现进 `commonMain`，鸿蒙构建会因缺依赖而失败；
  单独源集让 Android / iOS / Desktop 三方共享实现，鸿蒙继续用内存实现，边界清晰。
- **驱动与落点**：

| 平台 | 驱动 | 数据库位置 | 工厂 |
| --- | --- | --- | --- |
| Android | `AndroidSqliteDriver` | 应用私有目录 `personalwiki.db` | `createAndroidNoteRepository(context)` |
| iOS | `NativeSqliteDriver` | 应用沙盒（Documents） | `createIosNoteRepository()` |
| Desktop | `JdbcSqliteDriver` | `~/.personalwiki/personalwiki.db` | `createDesktopNoteRepository()` |
| HarmonyOS | 无（内存） | — | `InMemoryNoteRepository`（`AppContainer` 默认值） |

- **首启动与迁移**：仓库构造时若表为空则灌入 `SampleNotes`；Desktop 侧在创建驱动**之前**判断文件是否存在，只有新库才 `Schema.create`，
  避免二次启动 `CREATE TABLE` 冲突。后续加字段走 SQLDelight `.sqm` 迁移文件。
- **对外数据流**：`observeNotes(): Flow<List<Note>>` 由 `MutableStateFlow` 缓存，每次写操作后重查全表推送；UI 只依赖 Flow。

## 4. 装配与导航

- `AppContainer`：`noteRepository` + `settings` 两个长生命周期对象；`DefaultAppContainer(noteRepository, settings)` 允许注入，
  平台入口（`MainActivity` / `MainViewController` / `main.kt`）传入带持久化的仓库；`rememberAppContainer()` 默认给内存实现，供预览与鸿蒙使用。
- `Navigator`：`sealed interface Screen { Notes / Settings / NoteEditor(noteId?) }` + `mutableStateListOf` 返回栈，
  提供 `current / canGoBack / push / pop / switchTab`；`App` 里用 `BackHandler` 接系统返回。
- 主题：`AppSettings.themeMode`（`System / Light / Dark`）→ `PersonalWikiTheme(darkTheme)`，切换即时生效。

## 5. 构建矩阵

| 任务 | 作用 | 备注 |
| --- | --- | --- |
| `:androidApp:assembleDebug` | Android APK | 依赖 `:composeApp` 的 AAR |
| `:composeApp:desktopTest` | 共享单测（JVM） | 14 个用例（内存仓库 4 / SQLDelight 5 / 时间格式 5） |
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

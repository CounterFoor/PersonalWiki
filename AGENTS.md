# AGENTS.md · 给 AI Agent 的项目速览

> 羽记（Plume）/ PersonalWiki：本地优先的个人知识库，一份 Kotlin Multiplatform 代码跑在
> Android / iOS / Desktop / HarmonyOS 上，外加自托管的云同步服务与浏览器 PWA 客户端。
> 本文是给 agent 的单入口摘要；细节以各目录 README 与 `docs/` 为准。

## 1. 先读什么

| 你想做的事 | 读这份 |
| --- | --- |
| 了解总体架构、分层、数据层 | [docs/architecture.md](docs/architecture.md) |
| 找某个特性的行为与设计 | [docs/features/README.md](docs/features/README.md)（索引 + 平台矩阵 + 路线图） |
| 看一个完整的特性文档示例 | [docs/features/cloud-sync.md](docs/features/cloud-sync.md) |
| 改云同步协议 / 客户端 | [docs/cloud-sync-protocol.md](docs/cloud-sync-protocol.md)（契约，以它为准） |
| 跑云服务 / 看环境变量 | [server/README.md](server/README.md) |
| 改 Web 客户端 | [web/README.md](web/README.md) |
| 打包桌面端 / 平台状态 | [README.md](README.md) / [README.zh-CN.md](README.zh-CN.md) |
| 鸿蒙侧构建 | [harmony/README.md](harmony/README.md) |

## 2. 技术栈

| 部分 | 技术 |
| --- | --- |
| 共享 App | Kotlin 2.4.21 · Compose Multiplatform 1.12.2 · Material 3 |
| 本地存储（Android / iOS / Desktop） | SQLDelight 2.4.1（`composeApp/src/sqliteMain/sqldelight/`） |
| 构建 | Gradle 9.6.1 · AGP 9.5.1 · JDK 21 · compileSdk / targetSdk 37 |
| 云服务 `server/` | Node.js ≥ 22.5（内置 `node:sqlite`）· 零 npm 依赖 · ESM |
| Web 客户端 `web/` | 零构建、零依赖的原生 ES 模块 PWA（IndexedDB） |
| 鸿蒙 `harmony/` | 独立 Gradle 构建：Kotlin 2.2.21-1.3.0 / CMP 1.9.2-1.3.0，复用 `composeApp/src/commonMain/kotlin` |

平台状态：Windows 10/11 ✅（便携 `Plume.exe`）· Android ✅（API 26+）· HarmonyOS ✅（真机验证）·
iOS 🚧（Xcode 壳工程与 framework 就绪；CI 已编译 iOS 目标并链接模拟器 framework，尚未在模拟器里跑过）。

## 3. 仓库结构

```
composeApp/                KMP 共享模块（UI + 业务逻辑 → Android AAR / iOS framework / JVM）
  src/commonMain/kotlin/   App、navigation、domain、wiki、markdown、image、di、settings、cloud/*
  src/sqliteMain/          SQLDelight schema（Note.sq / Topic.sq / Wiki.sq）与仓库实现
  src/{android,ios,desktop}Main/  各平台 actual 实现（含 cloud/ 传输与状态存储）
  src/desktopTest/         JVM 单测（共享逻辑 + 桌面外壳 + 云同步端到端）
androidApp/                Android 应用壳（AGP 9 要求独立 app 模块）
iosApp/                    Xcode 壳工程（SwiftUI + ComposeView）
harmony/                   HarmonyOS Gradle 构建（fork 版本，复用 commonMain 源码）
harmonyApp/                DevEco 工程（ArkTS 页面 + NAPI 桥）
server/                    Plume Cloud 云同步服务（Node.js + SQLite，托管 web/）
web/                       浏览器 PWA 客户端
docs/                      架构、特性文档、云同步协议、品牌
scripts/  dist/            Windows 辅助脚本与便携打包产物
```

关键分层（`commonMain`）：`ui/`（`theme/` 设计令牌、`components/` 公共组件、Canvas 手绘图标）→
`navigation/`（`Screen` 密封接口 + 手写 `Navigator` 返回栈）→ `di/AppContainer` 唯一装配点 →
`domain/`（纯 Kotlin 接口）→ `wiki/`、`markdown/`、`image/`、`data/`、`platform/`（expect/actual）。
依赖方向自上而下，`domain` 不依赖平台类型。桌面端（`isDesktopPlatform`）用三栏 `DesktopWorkspace`
替换 Navigator；手机端走 `Screen` + 底部 Tab。

## 4. 常用命令

统一前置：Gradle 用仓库自带 wrapper（Windows `gradlew.bat`，macOS / Linux `./gradlew`）；需要 JDK 21。

```bash
# ---- 构建 / 运行 ----
gradlew.bat :androidApp:assembleDebug          # Android debug APK → androidApp/build/outputs/apk/debug/
gradlew.bat :composeApp:run                    # 运行桌面窗口（480x820）
gradlew.bat :composeApp:createDistributable -Pcompose.desktop.application.downloadWix=false
                                               # 便携 Windows 包 → composeApp/build/compose/binaries/main/app/Plume/Plume.exe
                                               #（跳过 WiX 下载时需设置环境变量 WIX_PATH 指向任意已存在目录）
./gradlew :composeApp:packageDmg               # 仅 macOS：DMG → composeApp/build/compose/binaries/main/dmg/
```

iOS：用 Xcode 打开 `iosApp/iosApp.xcodeproj`（Build Phase 调用
`:composeApp:embedAndSignAppleFrameworkForXcode`）。CMP 1.12.x 没有 `iosX64` 产物，只保留
`iosArm64` / `iosSimulatorArm64`。

鸿蒙（需 DevEco SDK）：

```bash
cd harmony && ./gradlew.bat :shared:publishDebugBinariesToHarmonyApp
cd ../harmonyApp && hvigorw.bat assembleHap --mode module -p product=default -p buildMode=debug
```

```bash
# ---- 测试 ----
gradlew.bat :composeApp:desktopTest             # 共享单测 + 桌面外壳 + 平台端到端（JVM）
cd server && npm test                           # node --test test/  （51 个测试，临时库 + 随机端口）
cd web    && npm test                           # node --test test/  （95 个测试，纯 ESM，注入 fetch/存储）
cd web    && node e2e/browser-smoke.mjs         # 可选：真实浏览器冒烟（需 Chrome/Edge）

# ---- 云同步本地运行 ----
cd server && npm start                          # = node src/main.mjs，默认 http://127.0.0.1:8787
cd server && node --test test/*.test.mjs        # CI 在 Node 22 上用的写法（显式文件列表）
```

云服务环境变量：`PLUME_CLOUD_HOST`（默认 `127.0.0.1`）、`PLUME_CLOUD_PORT`（`8787`）、
`PLUME_CLOUD_DB`（`server/data/plume-cloud.db`）、`PLUME_CLOUD_WEB_DIR`（`web/`）、
`PLUME_CLOUD_TOKEN_TTL_DAYS`（`30`）。浏览器打开服务地址即可用 Web 客户端；App 内是
`设置 → 云同步`，填入服务地址与账号。服务端零依赖，不需要 `npm install`。

## 5. 云同步要点（改代码前必读）

- 四类同步记录：`notes`、`pages`（Wiki 页面）、`sources`（来源文档）、`topics`（知识网络/主题）。
- 冲突用 LWW（按 `updatedAt` 毫秒时间戳）：大者胜；时间戳相同且内容相同幂等；时间戳相同但内容不同
  → **服务端版本胜出**，客户端采用云端并提示冲突条数。删除用墓碑（`deleted: true` + `updatedAt`）。
- 每用户单调递增的 `seq`，客户端按游标增量拉取（`GET /api/v1/sync/pull?since=&limit=`），
  批量推送 `POST /api/v1/sync/push`（单批 ≤ 1000 条，整批校验、一个事务、任何一条非法整批拒绝）。
- 认证：`POST /api/v1/auth/register|login|logout`、`GET /api/v1/auth/me`、`GET /api/v1/health`；
  除 health 与认证接口外都要 `Authorization: Bearer <token>`。错误统一 `{error:{code,message}}`。
- 安全：scrypt 口令哈希、token 只存 SHA-256 摘要、登录限流（按用户名 + TCP 对端 IP）、参数化 SQL、
  静态文件防路径穿越；**云端正文明文存储，没有端到端加密**；默认只监听 `127.0.0.1`，公网需自备 TLS 反向代理。
- 客户端都本地优先：先写本机并标脏，编辑后约 1.5 秒防抖同步，另有联网恢复、窗口聚焦、30 秒周期触发。
  首次登录会把本机已有内容标脏上传（未改动的示例数据除外）；换账号只拉新账号云端内容。
- 协议以 `docs/cloud-sync-protocol.md` 为准；服务端实现见 `server/README.md` 的「实现取舍」一节，
  Web 客户端行为与限制见 `web/README.md`，KMP 接入状态见 `docs/features/cloud-sync.md`。

## 6. 代码与文档约定

- **改特性就更新文档**：新增特性在 `docs/features/` 加 `<feature>.md` 并在
  [docs/features/README.md](docs/features/README.md) 登记；影响模块/数据层时同步更新
  [docs/architecture.md](docs/architecture.md)。特性文档固定结构：目标 → 用户可见行为 →
  代码设计（文件与类型）→ 数据流 → 边界与未实现 → 验证方式。
- **文档语言**：`docs/`、`server/README.md`、`web/README.md`、本文为中文；根 `README.md` 为英文，
  中文版是 `README.zh-CN.md`，两版内容保持同步，代码/命令/文件名保持原样。
- UI 只消费 `ui/theme` 令牌与 `ui/components`，不写死颜色字号；图标用 Canvas 手绘（不要引入
  `material-icons-extended`，CMP 1.12.2 不适用）。
- 桌面端专属能力放 `desktopMain/.../shell/`，commonMain 通过 `isDesktopPlatform` 与 `ShellBridge` 接入。
- 同步协议改动必须同时更新 `docs/cloud-sync-protocol.md`、`server/`、`web/` 与 KMP 客户端
  （`composeApp/src/*Main/kotlin/com/asd/plume/cloud/`），并补对应测试。
- 测试偏好：纯逻辑写单元测试；服务端测试用临时目录库 + 随机端口（`createApp`/`startServer`，
  `port: 0`），不碰 `server/data/`；Web 测试通过依赖注入替换 `fetch` 与存储，不依赖浏览器。

## 7. 已知约束与容易踩的坑

- **AGP 9**：`com.android.application` 不能与 KMP 插件同模块 → `androidApp` 只是空壳，
  `composeApp` 是 `com.android.kotlin.multiplatform.library` 库模块。
- **SQLDelight 没有 ohos 产物**：持久化实现放 `sqliteMain`，鸿蒙构建只收 `src/commonMain/kotlin`
  源文件并用 `InMemory*` / `File*` 仓库；不要把平台库依赖带进 `commonMain`。
- **`settings.gradle.kts` 的阿里云镜像只在非 CI 环境启用**：GitHub Actions 上（`CI=true`）阿里云
  镜像会 502 导致 Gradle 禁用仓库、Kotlin/Native 工具链下载失败；CI 上只用 google / mavenCentral /
  gradlePluginPortal。不要在 CI 路径重新引入镜像。
- **KMP 本地测试与 CI 的 Node 版本差异**：本地 Node 26 上 `node --test test/` 可用，Node 22 的 CI
  必须写 `node --test test/*.test.mjs`（目录参数在 Node 22 上会报 `Cannot find module`）。
- **macOS runner 容量**：GitHub Actions 上 `macos-15`（arm64）池子经常排队超时被取消，
  CI 用 `macos-15-intel`；桌面测试、DMG、iOS 编译合并在同一个 `macos` job 里跑。
- **Gradle wrapper 可执行位**：`gradlew` 在 git 里是普通文件，CI 需要先 `chmod +x gradlew`。
- **`git push` 推送 `.github/workflows/` 需要 token 带 `workflow` scope**；当前仓库为公开仓库，
  默认分支 `main`；推送前确认工作树干净、测试全绿。
- Markdown 是手写轻量解析（非 CommonMark）：嵌套列表、HTML、表格对齐未实现；`#` 与 `##` 渲染为同级。
- 图片仓库在 iOS / 鸿蒙为不支持实现（只提示占位）；删除笔记不清理图片文件（孤儿图片待做）。
- 鸿蒙端云同步只写了核心源码，HTTP 传输未接入（占位传输，界面提示暂不支持）。
- 许可证未定（README 标注 TBD，"all rights reserved"），不要新增与许可有关的声明。
- 本地数据库升级目前靠 `SchemaUpgrade.ensure` 幂等补表补列，正式迁移应换成 SQLDelight `.sqm`。

## 8. 交付前自检

1. 改动涉及的 Gradle 测试 / `server` 测试 / `web` 测试全部通过（按上面命令）。
2. 同步更新了受影响的文档（特性文档、架构文档、协议文档、两个 README）。
3. 需要 CI 时：`git push origin main`，确认 `.github/workflows/ci.yml` 的 `macos` 与 `web-tests`
   两个 job 都绿（macOS job 产出 `plume-macos-dmg` 与 `composeapp-ios-simulator-framework` 两个 artifact）。
4. 不要把 `server/data/`（已 gitignore）或构建产物提交进仓库。

# 羽记 · Plume

个人知识管理 App（Android / iOS / Windows 桌面 / HarmonyOS），使用 **Kotlin Multiplatform + Compose Multiplatform**，UI 与业务逻辑跨平台共享。

> 团队 **ASD**（Advanced Software Development）。命名与图标见 [docs/branding/README.md](docs/branding/README.md)，
> 包名统一为 `com.asd.plume`（鸿蒙 `com.asd.plume.app`）。

## 文档

- [docs/architecture.md](docs/architecture.md)：总体架构、模块拓扑、数据层与构建矩阵
- [docs/features/](docs/features/README.md)：特性文档目录（每个特性一份：行为 + 代码设计）
  - 框架与导航 · 笔记 · 持久化 · 设置与主题 · 平台接入 · 知识网络
  - [网络选择器](docs/features/wiki-network-picker.md)：最近使用 3 个 + 全量抽屉（搜索 / 未归属 / 新建）、`lastUsedAt` 与老库迁移
  - [Markdown 编辑](docs/features/markdown-editor.md)：端侧编辑 / 预览、语法矩阵、`ImageStore` 契约与四端图片实现
  - [llm-wiki](docs/features/llm-wiki.md)：AI 维护的个人维基（移植自 [lucasastorian/llmwiki](https://github.com/lucasastorian/llmwiki)）
  - [llm-wiki 4+1 视图](docs/features/llm-wiki-4plus1.md)：逻辑 / 进程 / 开发 / 物理 / 场景
  - [设计系统](docs/features/ui-design-system.md)：设计令牌、Canvas 自绘图标、公共组件与界面重构
  - [Windows 桌面](docs/features/windows-desktop.md)：原生菜单栏、快捷键、数据目录与 jpackage 打包
  - [Windows 桌面外壳](docs/features/windows-desktop-shell.md)：系统托盘、关闭三态、单实例与 `.md` 转发、文件关联、窗口几何 / DPI / 多显示器
- [docs/branding/](docs/branding/README.md)：命名（羽记 / Plume）、包名、应用图标与生成脚本

## 技术栈

| 组件 | 版本 | 说明 |
| --- | --- | --- |
| Kotlin | 2.4.21 | KMP 主线 |
| Compose Multiplatform | 1.12.2 | 共享 UI（Material 3） |
| AGP / Gradle | 9.5.1 / 9.6.1 | Android 构建（AGP 9 起 KMP 需拆库模块） |
| kotlinx-coroutines | 1.11.0 | Flow 数据流 |
| SQLDelight | 2.4.1 | 三端本地持久化（Android / iOS / Desktop 共用 schema） |
| compileSdk / targetSdk / minSdk | 37 / 37 / 26 | Android 8.0+ |
| AndroidX Activity Compose | 1.13.0 | Android 宿主 |
| JDK | 21 | Kotlin/JVM 与 AGP 9 要求 |
| 鸿蒙 fork（Kotlin / CMP） | 2.2.21-1.3.0 / 1.9.2-1.3.0 | CPF-KMP-CMP 社区适配，独立构建，见下 |

目标平台：Android（`com.android.kotlin.multiplatform.library` 提供 AAR）、`iosArm64` / `iosSimulatorArm64`（静态 framework `ComposeApp`）、`jvm("desktop")`，
以及 HarmonyOS 的 `ohosArm64` / `ohosX64`（由 `harmony/` 独立构建产出 `libkn.so`）。

> CMP 1.12.x 已不再发布 `iosX64`（Intel 模拟器）产物，因此只保留真机与 Apple Silicon 模拟器两个 iOS 目标。

## 模块结构

AGP 9 起 `com.android.application` 不能与 `org.jetbrains.kotlin.multiplatform` 插件共存于同一模块
（报错：`The 'com.android.application' plugin is not compatible with the 'org.jetbrains.kotlin.multiplatform' plugin since AGP 9.0`），
因此 Android 入口被拆成独立的空壳模块：

```
Plume/
├── composeApp/                     # KMP 共享模块（UI + 业务逻辑），产出 AAR / framework / JVM 库
│   └── src/
│       ├── commonMain/kotlin/com/asd/plume/
│       │   ├── App.kt              # 应用入口：主题 + 导航分发 + 返回键
│       │   ├── di/                 # AppContainer：仓库 / 设置的装配点
│       │   ├── navigation/         # Screen 与 Navigator（手写轻量路由）
│       │   ├── domain/             # Note / Topic / 仓库接口
│       │   ├── wiki/               # 维基层：脚注与跨链解析、引用图、lint、搜索（纯 Kotlin）
│       │   ├── markdown/           # 轻量 Markdown 解析（块级 + 行内）与插入片段计算
│       │   ├── image/              # ImageStore 契约、image:// 引用规则、导入服务
│       │   ├── data/               # InMemory 仓库（预览 / 鸿蒙）+ 示例数据
│       │   ├── platform/           # expect 平台能力（platformName / nowMillis）
│       │   ├── settings/           # AppSettings（主题模式等偏好）
│       │   ├── ui/components/      # 共用组件（底部导航栏）
│       │   ├── ui/theme/           # 主题（明暗两套蓝色系）
│       │   ├── ui/notes/           # 笔记列表 / 搜索
│       │   ├── ui/note/            # 笔记编辑页
│       │   ├── ui/wiki/            # 百科：页面列表 / 页面详情 / 引用图谱 / 体检
│       │   └── ui/settings/        # 设置页（外观 / 存储 / 关于）
│       ├── androidMain/            # MainActivity、actual 实现、AndroidSqlite 仓库工厂
│       ├── iosMain/                # MainViewController、actual 实现、NativeSqlite 仓库工厂
│       ├── desktopMain/            # 桌面窗口入口、actual 实现、JdbcSqlite 仓库工厂
│       │   ├── main.kt             # 参数解析 → 单实例 → 窗口 / 菜单 / 托盘装配
│       │   └── shell/              # 托盘、关闭策略、单实例协议、文件关联、几何、导入、拖拽
│       ├── sqliteMain/             # SQLDelight 实现（schema + 笔记 / 维基 / 网络仓库）
│       │   ├── kotlin/com/asd/plume/data/SqlDelightNoteRepository.kt
│       │   ├── kotlin/com/asd/plume/data/SqlDelightWikiRepository.kt
│       │   ├── kotlin/com/asd/plume/data/SqlDelightTopicRepository.kt
│       │   ├── kotlin/com/asd/plume/data/SchemaUpgrade.kt
│       │   ├── sqldelight/com/asd/plume/db/Note.sq
│       │   ├── sqldelight/com/asd/plume/db/Wiki.sq
│       │   └── sqldelight/com/asd/plume/db/Topic.sq
│       └── commonTest/             # 共享单元测试
├── androidApp/                     # Android 应用壳（仅清单 + 打包配置，无业务代码）
│   ├── build.gradle.kts            # applicationId com.asd.plume，依赖 :composeApp
│   └── src/main/AndroidManifest.xml# launcher Activity 指向共享模块里的 com.asd.plume.MainActivity
├── iosApp/                         # Xcode 壳工程（SwiftUI + ComposeView）
├── harmony/                        # 鸿蒙独立 Gradle 构建（fork 版本，产出 libkn.so）
│   ├── settings.gradle.kts         # 仓库指向 CPF fork 的 maven-public
│   └── shared/build.gradle.kts     # srcDir 指向 ../composeApp/src/commonMain/kotlin
├── harmonyApp/                     # DevEco Studio 工程（ArkTS 页面 + NAPI 桥 + CMake）
├── docs/                           # architecture.md（总体架构，根目录）
│   └── features/                   # 特性设计文档：每个特性一份（行为 + 代码设计）
├── gradle/libs.versions.toml       # 版本目录
└── gradlew(.bat)                   # Gradle Wrapper 9.6.1
```

## 环境要求

- **JDK 21**（`JAVA_HOME` 指向 JDK 根目录）
- **Android SDK**：`platforms;android-37.0`、`build-tools;37.0.0`、`platform-tools`，路径写入 `local.properties` 的 `sdk.dir`
  （注意 SDK 现按 minor 版本发布：`android-37` 不存在，实际包名是 `android-37.0` / `37.1` / `37.2`）
- **iOS 构建**：仅 macOS + Xcode 15+（Windows 上 iOS 目标不参与编译，`kotlin.native.ignoreDisabledTargets=true`）

本机（Windows 开发机）已就绪的路径：

- JDK：`C:\Users\MavorsL\.jdks\jdk-21.0.13.1+2`
- Android SDK：`C:\Users\MavorsL\AppData\Local\Android\Sdk`
- Gradle Wrapper 发行版走腾讯镜像（GitHub 不可达），见 `gradle/wrapper/gradle-wrapper.properties`

## 常用命令

Windows 上 `./gradlew`（sh 脚本）会被 MSYS 路径转换搞坏，请直接用 `gradlew.bat`：

```bat
:: Android：构建 debug APK → androidApp/build/outputs/apk/debug/
gradlew.bat :androidApp:assembleDebug

:: Windows / macOS / Linux：本机直接运行（480x820 窗口，Windows 带原生菜单栏与快捷键）
gradlew.bat :composeApp:run

:: Desktop 视觉走查 / 截图：直接打开指定屏幕（笔记 / 百科 / 图谱 / 体检 / 设置 / 页面详情）
set PLUME_START=wiki
gradlew.bat :composeApp:run
:: 取值：wiki | graph | lint | settings | page；不设则为笔记列表

:: 共享单元测试（JVM 目标，验证 commonTest）
gradlew.bat :composeApp:desktopTest

:: Android 模拟器（本地 AVD 名 wiki）：启动 → 安装 → 拉起
%ANDROID_HOME%\emulator\emulator.exe -avd wiki
%ANDROID_HOME%\platform-tools\adb.exe install -r androidApp\build\outputs\apk\debug\androidApp-debug.apk
%ANDROID_HOME%\platform-tools\adb.exe shell am start -n com.asd.plume/com.asd.plume.MainActivity

:: 干净重建
gradlew.bat clean :androidApp:assembleDebug
```

macOS / Linux 上把 `gradlew.bat` 换成 `./gradlew` 即可。

iOS：在 macOS 上用 Xcode 打开 `iosApp/iosApp.xcodeproj` 直接运行；Xcode 的构建阶段会调用
`./gradlew :composeApp:embedAndSignAppleFrameworkForXcode` 编译并嵌入 Kotlin framework。

### Windows 桌面打包

```bash
# 便携版（Plume.exe + 内置 JRE，137 MB，免安装）
WIX_PATH="<任一已存在目录>" ./gradlew.bat :composeApp:createDistributable \
  -Pcompose.desktop.application.downloadWix=false
# 产物：composeApp/build/compose/binaries/main/app/Plume/Plume.exe

# MSI 安装包（需要 WiX 3.11：安装后设 WIX_PATH，或不设让它自动下载）
./gradlew.bat :composeApp:packageMsi
```

数据目录：`%APPDATA%\ASD\Plume`（老版本 `~/.plume` 首次启动自动迁移）。平台入口与打包细节见
[docs/features/windows-desktop.md](docs/features/windows-desktop.md)，托盘 / 单实例 / 文件关联见
[docs/features/windows-desktop-shell.md](docs/features/windows-desktop-shell.md)。

### 命令行与 `.md` 文件关联

启动器是 GUI 子系统（没有控制台），所以 CLI 结果要写到 `--report <文件>` 再读：

```bat
rem 打开一个 Markdown 文件（相对路径按当前目录解析；已有实例则转发给它）
Plume.exe --open "D:\notes\今日.md"
Plume.exe "D:\notes\今日.md"

rem 查看 / 登记 / 取消关联（HKCU，仅当前用户；--dry-run 只打印计划）
Plume.exe --status --report "%TEMP%\plume-status.txt"
Plume.exe --associate --report "%TEMP%\plume-assoc.txt"
Plume.exe --unassociate --report "%TEMP%\plume-unassoc.txt"

rem 便携版的包装脚本（自动定位 Plume.exe；/y 免确认、/dry-run、/status）
scripts\associate-windows.cmd /status
scripts\associate-windows.cmd /dry-run
scripts\associate-windows.cmd /y
scripts\unassociate-windows.cmd /y
```

`Plume.exe` 自己的退出码只有两个：**0 = 成功**（含转发给已运行实例并已完成）、**2 = 转发失败或请求被拒绝**；
转发失败不弹窗，界面提示由已运行的羽记显示；完整参数与约定见 `Plume.exe --help`。

两个 `.cmd` 负责等报告文件（最多约 90 s），读到后打印并删除。包装脚本自己的退出码：0 成功、1 取消、2 用法错误或找不到 `Plume.exe`、3 超时。
已有实例时命令会转发给它执行，客户端超时 20 s。

关联写到 `HKCU\Software\Classes` 下的 6 个键（ProgID `Plume.md`、`.md\OpenWithProgids`、`.md` 默认值、
`Applications\Plume.exe` 等），注册前把原值 `reg export` 备份到 `%APPDATA%\ASD\Plume\assoc-backup\`。
应用**不会**写 `FileExts\.md\UserChoice`：若系统里已有别的默认程序（例如 Typora），双击仍会打开它，
需要在「右键 → 打开方式 → 始终使用」里选一次羽记。

## 本地模拟器（Windows）

本机 Android SDK 里已经装好并注册了：

- **emulator 37.3.10**：`%ANDROID_HOME%\emulator`（走腾讯镜像手动解压，含 `package.xml`）
- **系统镜像**：`system-images;android-36;default;x86_64`（Android 16 / API 36，AOSP，844 MB）
- **AVD**：`~/.android/avd/wiki.avd`，profile 为 `pixel_6`（1080x2400、x86_64、2 GB RAM、swiftshader）
- 加速：`emulator-check accel` → WHPX 可用

无窗口启动（CI / 后台验证）：

```bat
emulator -avd wiki -no-window -no-audio -no-snapshot -gpu swiftshader_indirect
adb wait-for-device
adb shell getprop sys.boot_completed   :: 返回 1 表示已就绪
```

已验证：APK 安装后 `com.asd.plume/.MainActivity` 正常拉起，列表 / 新建 / 保存 / 设置 Tab 全流程无崩溃。

## HarmonyOS（鸿蒙）

鸿蒙的 Compose 支持来自 **CPF-KMP-CMP** 社区 SIG 的 fork，它固定在上游 **Kotlin 2.2.21 + CMP 1.9.2**，
与本工程主线的 Kotlin 2.4.21 + CMP 1.12.2 无法共存于同一个 Gradle 构建（一个构建只能有一个 Kotlin 插件版本），
因此拆成两套构建、共享同一份 `commonMain` 源码：

```
composeApp/src/commonMain/kotlin  ──┬─→ 主构建（Android / iOS / Desktop）
                                    └─→ harmony/shared（ohosArm64 / ohosX64）→ libkn.so → harmonyApp（.hap）
```

- `harmony/`：独立 Gradle 构建，仓库为 `https://maven.eazytec-cloud.com/nexus/repository/maven-public/`（fork 聚合仓），
  Gradle 8.14.7（腾讯镜像）。详见 [harmony/README.md](harmony/README.md)。
- `harmonyApp/`：DevEco Studio 工程，`EntryAbility` + `pages/Index.ets` 通过 NAPI（`libentry.so`）创建
  `ArkUIViewController` 并用 `Compose({ controller })` 承载共享 UI；CMake 链接 `libkn.so` 与 `@cpf-kmp-cmp/compose` 的 `skikobridge`。
- 平台实现：`harmony/shared/src/ohosMain/.../Platform.ohos.kt`（`platformName = "HarmonyOS"`）。

**已验证**

```bat
cd harmony
gradlew.bat :shared:compileKotlinOhosArm64            :: BUILD SUCCESSFUL（4m 8s）
gradlew.bat :shared:linkDebugSharedOhosArm64          :: BUILD SUCCESSFUL（1m 17s）
gradlew.bat :shared:publishDebugBinariesToHarmonyApp  :: BUILD SUCCESSFUL（2m 14s）
```

- `commonMain` 的全部界面与业务代码在 CMP 1.9.2 fork 下源码级兼容（`ui-backhandler` 在 fork 里同样有 1.9.2-1.3.0 版本）。
- fork 的 `kotlin-native-prebuilt` 自带 OHOS 工具链，**无需另装 NDK** 即可链接出 `libkn.so`
  （arm64 67 MB / x86_64 64 MB，ELF），`libkn_api.h` 里已导出 `MainArkUIViewController` 与 `androidx_compose_ui_arkui_init`。
- 产物已投放：`harmonyApp/entry/libs/{arm64-v8a,x86_64}/libkn.so`、`harmonyApp/entry/src/main/cpp/include/*/libkn_api.h`。

**已验证：DevEco Studio 26.0.1.290 上完整打包 + 模拟器运行**

本机实测环境：DevEco Studio `D:\DevEcoStudio\DevEco Studio`（26.0.1.290），自带 HarmonyOS SDK
`sdk\default`（`apiVersion 26`、`HarmonyOS 26.0.1`、Beta1），hvigor 6.26.20。

```bat
:: 0) 首次：写 harmonyApp\local.properties（本机私有，已 gitignore）
::    local.deveco.path=D:\DevEcoStudio\DevEco Studio
::    hwsdk.dir=D:\DevEcoStudio\DevEco Studio\sdk
::    nodejs.dir=D:\DevEcoStudio\DevEco Studio\tools\node

:: 1) 拉 ArkTS 侧依赖（@cpf-kmp-cmp/compose:1.9.2-1.3.0）
cd harmonyApp
"D:\DevEcoStudio\DevEco Studio\tools\ohpm\bin\ohpm.bat" install --all

:: 2) 打包（必须直接用 DevEco 安装目录里的 hvigorw：all-in-one 模式靠脚本相对路径找内置插件，
::    拷到工程根会报 node_modules\@ohos\hvigor\bin\hvigor.js ENOENT）
set JAVA_HOME=C:\Users\MavorsL\.jdks\jdk-21.0.13.1+2
set DEVECO_SDK_HOME=D:\DevEcoStudio\DevEco Studio\sdk
set PATH=D:\DevEcoStudio\DevEco Studio\tools\node;%PATH%
"D:\DevEcoStudio\DevEco Studio\tools\hvigor\bin\hvigorw.bat" assembleHap --mode module -p product=default -p buildMode=debug --no-daemon
:: BUILD SUCCESSFUL in 19 s 573 ms
```

- 产物：`harmonyApp\entry\build\default\outputs\default\entry-default-unsigned.hap`（67 MB，
  内含 `libs\{arm64-v8a,x86_64}\{libkn,libskikobridge,libentry,libc++_shared}.so`）。
- 踩坑：`AppScope/app.json5` 的 `bundleName` 至少要三段（正则 `^(段\.){2,}段$`），
  `com.asd.plume` 会报 `Schema validate failed`，已改成 **`com.asd.plume.app`**。
- `compatibleSdkVersion` 仍是 `5.0.5(17)`：hvigor 用已装 SDK 26 的 native 头文件构建，HAP 声明 min API 17，
  可装到 API 24 的模拟器上。

**鸿蒙模拟器：未签名 HAP 也能直接装（已验证）**

```bat
:: 一次性：下载系统镜像（2.17 GB，无需登录）+ 建实例 + 启动
"D:\DevEcoStudio\DevEco Studio\tools\emulator\Emulator.exe" -license accept
"D:\DevEcoStudio\DevEco Studio\tools\emulator\Emulator.exe" -install -deviceType phone -osVersion "HarmonyOS 6.1.1(24)"
"D:\DevEcoStudio\DevEco Studio\tools\emulator\Emulator.exe" -create wiki -deviceType phone -osVersion "HarmonyOS 6.1.1(24)"
"D:\DevEcoStudio\DevEco Studio\tools\emulator\Emulator.exe" -start wiki -noWindow

:: 装包 + 启动（hdc 来自 sdk\default\openharmony\toolchains）
hdc.exe list targets                      :: 127.0.0.1:5555
hdc.exe -t 127.0.0.1:5555 install harmonyApp\entry\build\default\outputs\default\entry-default-unsigned.hap
hdc.exe -t 127.0.0.1:5555 shell "aa start -a EntryAbility -b com.asd.plume.app"
```

运行结果（1280×2832）：笔记列表、百科列表（按知识网络与标签筛选 + 3D/图谱/体检入口）、百科详情（含「分享本页」）、设置页（含华为账号分组）、
笔记编辑（话题胶囊 + 字数）均正常，截图见 `docs/screenshots/harmony-*.jpeg`。模拟器镜像对未签名 HAP 不做校验，所以**签名不是本地跑通的前置条件**；
上真机 / 分发仍需在 DevEco 登录华为账号后走 *Automatically generate signature*。

已知限制：

- 模拟器首次聚焦输入框会拉起「小艺输入法」设置向导，`uitest uiInput` 的点击可能被该系统窗口吞掉，自动化偶尔只能注入单个字符；手工键盘输入不受影响。
- 系统分享面板已在模拟器验证可用（含华为分享 / 复制 / 打印 / 添加至中转站）；账号登录需要 AGC 配置后才能成功；见 [docs/features/harmony-system-integration.md](docs/features/harmony-system-integration.md)。
- 华为账号登录需要 AGC 配置 `client_id` 与证书指纹，未配置时点「登录」会显示「登录失败」，这是刻意的失败态而不是伪造登录。

> 说明：本项目未在 `harmonyApp` 内保留签名文件；`build-profile.json5` 的 `signingConfigs` 由 DevEco 自动生成，属本机私有配置。
> 渲染后端默认 `fusion-renderer`（对接鸿蒙 Render Service），可在 `harmony/gradle.properties` 用 `rendererBackend=skia` 切回 Skia 自渲染。

## 当前实现状态

- ✅ 应用框架：`AppContainer` 依赖装配、`Screen`/`Navigator` 手写导航（含返回栈与系统返回键）、底部三个 Tab（笔记 / 百科 / 设置）
- ✅ 设计系统：集中式设计令牌（颜色 / 字体 / 圆角 / 间距）+ `Canvas` 自绘图标（不依赖 material-icons）+ 公共组件
  （渐变头图、统计徽章、胶囊搜索、标签胶囊、空态、分段控件）；八个屏幕全部按新视觉重构，页面切换有淡入位移转场，
  见 [docs/features/ui-design-system.md](docs/features/ui-design-system.md)；截图 `docs/screenshots/desktop-*.png`
- ✅ 笔记列表、搜索过滤、新建 / 编辑 / 删除、相对时间显示
- ✅ 端侧 Markdown：编辑 / 预览切换、标题 / 列表 / 引用 / 代码块 / 表格 / 任务列表 / 基础行内样式渲染；
  插入图片（`![alt](image://<id>)`，图片复制进应用数据目录）—— Desktop 文件对话框、Android 系统选择器，
  iOS / 鸿蒙给「暂不支持」提示；解析、引用规则与各平台 `ImageStore` 见 [docs/features/markdown-editor.md](docs/features/markdown-editor.md)
- ✅ 百科（llm-wiki 移植）：页面规范 lint、脚注与跨链解析成引用图、分块搜索（页面 / 源 / 批注）、页面详情（引用来源 / 相关页面 / 被引用）、
  图谱视图、体检视图；设计见 [docs/features/llm-wiki.md](docs/features/llm-wiki.md)
- ✅ 设置页：主题三选（跟随系统 / 浅色 / 深色，实时生效）、存储说明、关于（运行平台取自 `expect val platformName`）
- ✅ Windows 桌面外壳：系统托盘与关闭三态、单实例与 `.md` 转发、文件关联（HKCU 六键 + 回滚）、窗口几何 / DPI / 多显示器、拖拽与右键菜单；设计、注册表与命令见 [docs/features/windows-desktop-shell.md](docs/features/windows-desktop-shell.md)（已验收：t9 / t10，208 tests；边界见该文 §10.1）
- ✅ Android（API 36 模拟器）与 Desktop（Windows 窗口）实机启动验证；`desktopTest` 覆盖共享 UI 与桌面外壳，用例总数与最近一次结果见 [docs/features/windows-desktop-shell.md](docs/features/windows-desktop-shell.md) 第 9.1 节
- ✅ 鸿蒙脚手架：`harmony/` 独立构建（共享 `commonMain`）+ `harmonyApp/` DevEco 工程；
  `compileKotlinOhosArm64` / `linkDebugSharedOhosArm64` / `publishDebugBinariesToHarmonyApp` 全部通过
- ✅ 鸿蒙打包与运行：hvigor `assembleHap` 产出 67 MB HAP（arm64-v8a + x86_64），在 HarmonyOS 6.1.1(24) 模拟器上安装并启动，
  笔记列表 / 百科列表与详情 / 设置 / 编辑保存全流程通过，截图见 `docs/screenshots/harmony-*.jpeg`
- ⏳ 鸿蒙签名与真机：模拟器对未签名 HAP 不校验；上真机/分发需在 DevEco 登录华为账号后自动生成签名
- ✅ 数据层：SQLDelight 2.4.1 替换内存仓库，Android / iOS / Desktop 共用 `Note.sq` / `Wiki.sq` schema，
  驱动与库文件位置见 [docs/architecture.md](docs/architecture.md#3-数据层)；`sqliteMain` 独立源集，鸿蒙构建不受影响
- ✅ 鸿蒙持久化：SQLDelight 无 ohos 产物，改为应用沙箱记录文件（`OhosStorage` + 四个 `File*Repository`），重启不丢；
  见 [docs/features/harmony-persistence.md](docs/features/harmony-persistence.md)
- ✅ 知识网络与标签：`Topic` 表示一个知识网络（一个图谱空间），文档（百科页 / 笔记）用多个 `tag` 归类；
  百科列表第一行只放「最近使用的 3 个网络 + 全部网络入口」，全量网络在底部抽屉里搜索 / 选择 / 新建（`last_used_at` 落库，老库自动补列），
  与标签筛选叠加；笔记列表按标签筛选；见 [docs/features/wiki-network-picker.md](docs/features/wiki-network-picker.md)
- ✅ 3D 沉浸视图：知识网络进入可旋转的立方体视图（26 个壳点布点、引用边、点节点直达文档、空闲自转），
  Compose Canvas 手写透视管线，三端共用；见 [docs/features/wiki-orbit-3d.md](docs/features/wiki-orbit-3d.md)，
  截图 `docs/screenshots/desktop-wiki-orbit.png`
- ✅ 系统能力（鸿蒙）：系统分享（Share Kit，面板已验证）、华为账号（Account Kit）登录态、侧滑返回回上层、系统栏配色跟随主题；
  见 [docs/features/harmony-system-integration.md](docs/features/harmony-system-integration.md)
- ⏳ 后续：全文搜索、标签管理页、Markdown 图片管理（iOS / 鸿蒙选择器、孤儿图片清理）、云同步
- ⏳ iOS：工程与 framework 配置已就绪，需在 macOS + Xcode 上首次验证

## 版本与镜像说明

`settings.gradle.kts` 与 `libs.versions.toml` 中的仓库优先使用阿里云镜像，其次 `google()` / `mavenCentral()`；
Gradle 发行版走 `mirrors.cloud.tencent.com`（本机访问 `services.gradle.org` 会重定向到 GitHub 并失败）。

> 注意：`org.jetbrains.compose.material:material-icons-extended` 在 Compose Multiplatform 1.12.2 无对应发布（404），
> 因此界面刻意不使用扩展图标库，统一用文字按钮与 `+` 号 FAB。

> Compose 依赖直接写在 `gradle/libs.versions.toml` 里（CMP 1.12 起 `compose.runtime` 等 DSL 访问器已废弃）；
> 其中 Material3 自 CMP 1.9 起独立发版，故 `composeMaterial3 = "1.9.0"` 与 `composeMultiplatform = "1.12.2"` 分开维护。

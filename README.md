# PersonalWiki

移动端个人知识管理 App（Android / iOS / Desktop），使用 **Kotlin Multiplatform + Compose Multiplatform**，UI 与业务逻辑跨平台共享。

## 技术栈

| 组件 | 版本 | 说明 |
| --- | --- | --- |
| Kotlin | 2.4.21 | KMP 主线 |
| Compose Multiplatform | 1.12.2 | 共享 UI（Material 3） |
| AGP / Gradle | 9.5.1 / 9.6.1 | Android 构建（AGP 9 起 KMP 需拆库模块） |
| kotlinx-coroutines | 1.11.0 | Flow 数据流 |
| compileSdk / targetSdk / minSdk | 37 / 37 / 26 | Android 8.0+ |
| AndroidX Activity Compose | 1.13.0 | Android 宿主 |
| JDK | 21 | Kotlin/JVM 与 AGP 9 要求 |

目标平台：Android（`com.android.kotlin.multiplatform.library` 提供 AAR）、`iosArm64` / `iosSimulatorArm64`（静态 framework `ComposeApp`）、`jvm("desktop")`。

> CMP 1.12.x 已不再发布 `iosX64`（Intel 模拟器）产物，因此只保留真机与 Apple Silicon 模拟器两个 iOS 目标。

## 模块结构

AGP 9 起 `com.android.application` 不能与 `org.jetbrains.kotlin.multiplatform` 插件共存于同一模块
（报错：`The 'com.android.application' plugin is not compatible with the 'org.jetbrains.kotlin.multiplatform' plugin since AGP 9.0`），
因此 Android 入口被拆成独立的空壳模块：

```
PersonalWiki/
├── composeApp/                     # KMP 共享模块（UI + 业务逻辑），产出 AAR / framework / JVM 库
│   └── src/
│       ├── commonMain/kotlin/com/personalwiki/
│       │   ├── App.kt              # 应用入口：主题 + 导航分发 + 返回键
│       │   ├── di/                 # AppContainer：仓库 / 设置的装配点
│       │   ├── navigation/         # Screen 与 Navigator（手写轻量路由）
│       │   ├── domain/             # Note / NoteRepository 接口
│       │   ├── data/               # InMemoryNoteRepository（占位实现）
│       │   ├── platform/           # expect 平台能力（platformName / nowMillis）
│       │   ├── settings/           # AppSettings（主题模式等偏好）
│       │   ├── ui/components/      # 共用组件（底部导航栏）
│       │   ├── ui/theme/           # 主题（明暗两套蓝色系）
│       │   ├── ui/notes/           # 笔记列表 / 搜索
│       │   ├── ui/note/            # 笔记编辑页
│       │   └── ui/settings/        # 设置页（外观 / 存储 / 关于）
│       ├── androidMain/            # MainActivity、actual 实现
│       ├── iosMain/                # MainViewController、actual 实现
│       ├── desktopMain/            # 桌面窗口入口、actual 实现
│       └── commonTest/             # 共享单元测试
├── androidApp/                     # Android 应用壳（仅清单 + 打包配置，无业务代码）
│   ├── build.gradle.kts            # applicationId com.personalwiki，依赖 :composeApp
│   └── src/main/AndroidManifest.xml# launcher Activity 指向共享模块里的 com.personalwiki.MainActivity
├── iosApp/                         # Xcode 壳工程（SwiftUI + ComposeView）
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

:: Desktop：本机直接运行（480x820 窗口）
gradlew.bat :composeApp:run

:: 共享单元测试（JVM 目标，验证 commonTest）
gradlew.bat :composeApp:desktopTest

:: Android 模拟器（本地 AVD 名 wiki）：启动 → 安装 → 拉起
%ANDROID_HOME%\emulator\emulator.exe -avd wiki
%ANDROID_HOME%\platform-tools\adb.exe install -r androidApp\build\outputs\apk\debug\androidApp-debug.apk
%ANDROID_HOME%\platform-tools\adb.exe shell am start -n com.personalwiki/com.personalwiki.MainActivity

:: 干净重建
gradlew.bat clean :androidApp:assembleDebug
```

macOS / Linux 上把 `gradlew.bat` 换成 `./gradlew` 即可。

iOS：在 macOS 上用 Xcode 打开 `iosApp/iosApp.xcodeproj` 直接运行；Xcode 的构建阶段会调用
`./gradlew :composeApp:embedAndSignAppleFrameworkForXcode` 编译并嵌入 Kotlin framework。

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

已验证：APK 安装后 `com.personalwiki/.MainActivity` 正常拉起，列表 / 新建 / 保存 / 设置 Tab 全流程无崩溃。

## 当前实现状态

- ✅ 应用框架：`AppContainer` 依赖装配、`Screen`/`Navigator` 手写导航（含返回栈与系统返回键）、底部两个 Tab（笔记 / 设置）
- ✅ 笔记列表、搜索过滤、新建 / 编辑 / 删除、相对时间显示
- ✅ 设置页：主题三选（跟随系统 / 浅色 / 深色，实时生效）、存储说明、关于（运行平台取自 `expect val platformName`）
- ✅ Android（API 36 模拟器）与 Desktop（Windows 窗口）实机启动验证；`desktopTest` 9 个用例绿
- ⏳ 数据层为内存实现 `InMemoryNoteRepository`（预置 3 条示例），**重启即丢失**
- ⏳ 持久化计划：SQLDelight（Android/iOS/Desktop 共用 schema）
- ⏳ 后续：全文搜索、标签体系、Markdown 渲染、云同步
- ⏳ iOS：工程与 framework 配置已就绪，需在 macOS + Xcode 上首次验证

## 版本与镜像说明

`settings.gradle.kts` 与 `libs.versions.toml` 中的仓库优先使用阿里云镜像，其次 `google()` / `mavenCentral()`；
Gradle 发行版走 `mirrors.cloud.tencent.com`（本机访问 `services.gradle.org` 会重定向到 GitHub 并失败）。

> 注意：`org.jetbrains.compose.material:material-icons-extended` 在 Compose Multiplatform 1.12.2 无对应发布（404），
> 因此界面刻意不使用扩展图标库，统一用文字按钮与 `+` 号 FAB。

> Compose 依赖直接写在 `gradle/libs.versions.toml` 里（CMP 1.12 起 `compose.runtime` 等 DSL 访问器已废弃）；
> 其中 Material3 自 CMP 1.9 起独立发版，故 `composeMaterial3 = "1.9.0"` 与 `composeMultiplatform = "1.12.2"` 分开维护。

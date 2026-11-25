# 特性设计：平台接入与打包

## 目标

四个平台共享同一份 `commonMain`，各平台只保留"宿主入口 + 驱动 + 打包配置"，避免重复实现。

## 平台矩阵

| 平台 | 入口 | 产物 | 验证状态 |
| --- | --- | --- | --- |
| Android | `MainActivity`（`androidApp` 空壳 + `composeApp` AAR） | `androidApp-debug.apk` | ✅ API 36 模拟器端到端 |
| iOS | `MainViewController`（`ComposeUIViewController`） | 静态 framework `ComposeApp` + `iosApp` Xcode 壳 | 🧪 需 macOS + Xcode |
| Desktop | `main()`（`application { Window(...) }`，480x820） | JVM 运行 / MSI·DMG·Deb 配置就绪 | ✅ Windows 实跑 |
| HarmonyOS | `MainArkUIViewController`（NAPI → `ComposeArkUIViewController`） | `libkn.so` + `entry-default-unsigned.hap` | ✅ HarmonyOS 6.1.1(24) 模拟器 |

## 代码设计

### Android

- `androidApp/build.gradle.kts`：`com.android.application`（AGP 9 起不能与 KMP 插件同模块），`applicationId com.personalwiki`，仅依赖 `:composeApp`，无源码。
- `composeApp/src/androidMain/kotlin/com/personalwiki/MainActivity.kt`：`enableEdgeToEdge()` + `setContent { App(DefaultAppContainer(createAndroidNoteRepository(applicationContext))) }`。
- `androidApp/src/main/AndroidManifest.xml` 的 launcher Activity 指向共享模块里的 `com.personalwiki.MainActivity`。

### iOS

- `composeApp/src/iosMain/kotlin/com/personalwiki/MainViewController.kt`：`ComposeUIViewController { App(...) }`，仓库用 `createIosNoteRepository()`。
- `iosApp/iosApp.xcodeproj`：target `iosApp`，脚本阶段跑 `./gradlew :composeApp:embedAndSignAppleFrameworkForXcode`，
  `FRAMEWORK_SEARCH_PATHS` 指 `composeApp/build/xcode-frameworks/$(CONFIGURATION)/$(SDK_NAME)`，`OTHER_LDFLAGS -framework ComposeApp`。
- 只保留 `iosArm64` / `iosSimulatorArm64`（CMP 1.12.x 无 `iosX64` 产物）。

### Desktop

- `composeApp/src/desktopMain/kotlin/com/personalwiki/main.kt`：`Window(title = "PersonalWiki", state = rememberWindowState(size = DpSize(480.dp, 820.dp)))`，
  仓库用 `createDesktopNoteRepository()`。
- 分发配置在 `compose.desktop.application.nativeDistributions`（Dmg / Msi / Deb，packageName `PersonalWiki`）。

### HarmonyOS

- **独立构建**：`harmony/settings.gradle.kts` 指向 CPF-KMP-CMP fork 仓库，`shared/build.gradle.kts` 用
  `kotlin.srcDir(rootProject.file("../composeApp/src/commonMain/kotlin"))` 复用源码（不复制）。
  原因：主线 Kotlin 2.4.21 / CMP 1.12.2 与 fork Kotlin 2.2.21 / CMP 1.9.2 不能共存于一个 Gradle 构建。
- **产物桥接**：`publishDebugBinariesToHarmonyApp` 把 `libkn.so` 拷到 `harmonyApp/entry/libs/<abi>/`、`libkn_api.h` 拷到 `entry/src/main/cpp/include/<abi>/`。
- **DevEco 工程**：`harmonyApp/entry/src/main/ets/pages/Index.ets` 调 `nativeApi.MainArkUIViewController()` 并交给 `Compose({...})`；
  CMake 链接 `@cpf-kmp-cmp/compose` 的 `skikobridge` 与 `libkn.so`。
- **打包**：`hvigorw assembleHap`（用 DevEco 内置的 `tools/hvigor/bin/hvigorw.bat`，cwd 为 `harmonyApp`），产物 67 MB，
  含 `libs/{arm64-v8a,x86_64}/{libc++_shared,libentry,libkn,libskikobridge}.so`。

## 构建命令

```bat
gradlew.bat :androidApp:assembleDebug          :: Android APK
gradlew.bat :composeApp:run                    :: 桌面窗口
gradlew.bat :composeApp:desktopTest            :: 共享单测（14 个用例）

:: 鸿蒙（在 harmony/ 下，用 fork 工具链）
gradlew.bat :shared:compileKotlinOhosArm64
gradlew.bat :shared:linkDebugSharedOhosArm64
gradlew.bat :shared:publishDebugBinariesToHarmonyApp
```

## 边界与未实现

- iOS 从未在真机/模拟器上跑过，Xcode 工程为手写 pbxproj，首次打开可能需要人工修签名与 Team。
- 鸿蒙真机需在 DevEco 登录华为账号自动生成签名；模拟器不校验未签名 HAP。
- 鸿蒙模拟器的「小艺输入法」向导会拦截 `uitest uiInput` 的点击，自动化只能注入单个字符。
- 未配置 CI（四端构建均在本机手工执行）。

## 验证方式

- Android：`adb install` + `am start`，列表 / 设置（Android 16 API 36）/ 新建保存流程截图。
- HarmonyOS：`hdc install entry-default-unsigned.hap` + `aa start`，列表 / 设置（HarmonyOS）/ 新建保存截图，存 `docs/screenshots/harmony-*.jpeg`（这批截图早于 2026-11-26 的界面重构，仅证明鸿蒙可运行；新版外观见 `docs/screenshots/desktop-*.png`）。
- Desktop：`:composeApp:run` 起窗 + `PrintWindow` 截图；读 `~/.personalwiki/personalwiki.db` 确认落库。

# harmony — HarmonyOS 侧独立 Gradle 构建

这个目录**不是**主工程的一部分，它是一个独立的 Gradle 构建，只负责一件事：
把 `composeApp/src/commonMain` 里的共享代码编译成鸿蒙可用的 Kotlin/Native 产物（`libkn.so` + `libkn_api.h`），
交给 `../harmonyApp`（DevEco Studio 工程）打包成 `.hap`。

## 为什么要单独一个 build

HarmonyOS 的 Compose 支持来自 **CPF-KMP-CMP** 社区 SIG 的 fork，它按「上游版本-鸿蒙适配版本」发布：

| 组件 | 主工程（Android/iOS/Desktop） | 鸿蒙 fork |
| --- | --- | --- |
| Kotlin | 2.4.21 | **2.2.21-1.3.0** |
| Compose Multiplatform | 1.12.2 | **1.9.2-1.3.0** |
| skiko | 1.12.x 配套 | 0.9.22.2-1.3.0 |
| kotlinx-coroutines | 1.11.0 | 1.10.2-1.0.0 |

一个 Gradle 构建里无法并存两个 Kotlin 插件版本，所以鸿蒙走第二套 build，
源码通过 `srcDir` 直接指向主工程目录，**不复制代码**：

```kotlin
commonMain {
    kotlin.srcDir(rootProject.file("../composeApp/src/commonMain/kotlin"))
}
```

平台相关的 `expect` 由 `shared/src/ohosMain/kotlin/com/personalwiki/platform/Platform.ohos.kt` 提供
（`platformName = "HarmonyOS"`、`nowMillis()` 用 `kotlin.time.Clock`）。

## 依赖仓库

```kotlin
maven("https://maven.eazytec-cloud.com/nexus/repository/maven-public/")
```

这个 `maven-public` 是 fork 的聚合仓：既代理 Maven Central，也托管
`org.jetbrains.kotlin:kotlin-gradle-plugin:2.2.21-1.3.0`、`org.jetbrains.compose:compose-gradle-plugin:1.9.2-1.3.0`、
`org.jetbrains.compose.ui:ui:1.9.2-1.3.0`、`kotlin-native-prebuilt:2.2.21-1.3.0` 等。
Gradle 发行版走腾讯镜像（`gradle-8.14.7`，Kotlin 2.2.21 兼容上限附近）。

## 常用命令

```bat
:: 编译共享代码到鸿蒙目标（不需要 DevEco SDK，已可用）
gradlew.bat :shared:compileKotlinOhosArm64
gradlew.bat :shared:compileKotlinOhosX64

:: 链接 libkn.so 并投放到 harmonyApp（需要 DevEco 的 HarmonyOS NDK）
gradlew.bat :shared:publishDebugBinariesToHarmonyApp
gradlew.bat :shared:publishReleaseBinariesToHarmonyApp
```

`publish*BinariesToHarmonyApp` 会生成：

- `harmonyApp/entry/libs/arm64-v8a/libkn.so`、`harmonyApp/entry/libs/x86_64/libkn.so`
- `harmonyApp/entry/src/main/cpp/include/{arm64-v8a,x86_64}/libkn_api.h`

## 当前验证状态

- ✅ `:shared:compileKotlinOhosArm64` **BUILD SUCCESSFUL**（4m 8s，2026-11-23）——
  说明 `commonMain` 的全部 UI/业务代码在 CMP 1.9.2 fork 下**源码级兼容**。
- ✅ `:shared:linkDebugSharedOhosArm64` / `OhosX64` **BUILD SUCCESSFUL**（1m 17s）——
  fork 的 `kotlin-native-prebuilt` 自带 OHOS 工具链，**不需要另外装 NDK** 就能链接出
  `libkn.so`（arm64 67 MB / x86_64 64 MB，ELF）与 `libkn_api.h`（含 `MainArkUIViewController`、`androidx_compose_ui_arkui_init`）。
- ✅ `:shared:publishDebugBinariesToHarmonyApp` **BUILD SUCCESSFUL**（2m 14s）——
  产物已落到 `harmonyApp/entry/libs/{arm64-v8a,x86_64}/libkn.so` 与 `entry/src/main/cpp/include/*/libkn_api.h`。
- ✅ `harmonyApp` 的 hvigor 打包 **BUILD SUCCESSFUL in 19s**（DevEco Studio 26.0.1.290 + HarmonyOS SDK 26.0.1 / API 26）：
  `entry-default-unsigned.hap` 67 MB，含 `libs\{arm64-v8a,x86_64}\{libkn,libskikobridge,libentry,libc++_shared}.so`。
- ✅ 在 HarmonyOS 6.1.1(24) 模拟器（`Emulator.exe -create wiki`）上 `hdc install` **未签名 HAP 直接成功**，
  `aa start -a EntryAbility -b com.asd.plume.app` 后列表 / 设置 / 新建 / 保存全流程正常。

## 打包与运行（本机实测）

```bat
:: 前置：harmonyApp\local.properties（已 gitignore，本机私有）
::   local.deveco.path=D:\DevEcoStudio\DevEco Studio
::   hwsdk.dir=D:\DevEcoStudio\DevEco Studio\sdk
::   nodejs.dir=D:\DevEcoStudio\DevEco Studio\tools\node

cd harmonyApp
"D:\DevEcoStudio\DevEco Studio\tools\ohpm\bin\ohpm.bat" install --all

set JAVA_HOME=C:\Users\MavorsL\.jdks\jdk-21.0.13.1+2
set DEVECO_SDK_HOME=D:\DevEcoStudio\DevEco Studio\sdk
set PATH=D:\DevEcoStudio\DevEco Studio\tools\node;%PATH%

:: 必须用安装目录里的 hvigorw，拷到工程根会找不到内置插件（all-in-one 模式）
"D:\DevEcoStudio\DevEco Studio\tools\hvigor\bin\hvigorw.bat" assembleHap --mode module -p product=default -p buildMode=debug --no-daemon
```

要点：

- `AppScope/app.json5` 的 `bundleName` 必须 **≥3 段**（`com.asd.plume.app`），否则 schema 校验失败。
- `bundleName` 变更后，DevEco 自动生成的 `.sign/sign-config.json5` 里的 profile 会与新包名不匹配（`00303074`），
  本仓库因此暂时注释掉 product 的 `signingConfig`，CLI 出未签名 HAP（模拟器可装）；真机/分发时在 DevEco 重新勾选自动签名即可。
- 模拟器：`Emulator.exe -install -deviceType phone -osVersion "HarmonyOS 6.1.1(24)"`（镜像 2.17 GB，无需登录）→
  `-create wiki -deviceType phone -osVersion "HarmonyOS 6.1.1(24)"` → `-start wiki -noWindow`；
  设备号 `127.0.0.1:5555`，`hdc` 在 `sdk\default\openharmony\toolchains\hdc.exe`。
- 未签名 HAP 在模拟器上可直接安装（镜像不校验签名）；真机/分发需要 DevEco 登录后自动签名。

`ohosMain` 里两份必须与 harmonyApp 对齐的文件：

- `MainArkUIViewController.kt`：`@CName("MainArkUIViewController")`，用 `ComposeArkUIViewController(env) { App() }`
  返回 ArkUI 控制器（`napi_init.cpp` 里 `nativeApi.MainArkUIViewController()` 就是它）。
- `Platform.ohos.kt`：`platformName` / `nowMillis` 的 actual 实现。

## 渲染后端

Compose 插件默认使用 `fusion-renderer`（对接鸿蒙 Render Service），如需退回 Skia 自渲染，
在 `harmony/gradle.properties` 加 `rendererBackend=skia`。

# 鸿蒙系统能力接入（华为账号 / 系统分享 / 返回键）

> 需求来源：用户反馈第 1、5、6、7 条——华为账号 SDK、Share Kit 文件分享、侧滑返回回首页（BUG）、知识网络按钮对比度（BUG）。

## 1. 账号（Account Kit）

| 位置 | 内容 |
| --- | --- |
| `composeApp/src/commonMain/kotlin/com/asd/plume/platform/AccountService.kt` | `data class AccountUser(id, nickname)`；`sealed interface AccountState { Unavailable / SignedOut / SigningIn / SignedIn(user) / Failed(message) }`；`interface AccountService { state: StateFlow<AccountState>; signIn(); signOut() }`；`UnavailableAccountService` 供其他平台使用 |
| `harmony/shared/src/ohosMain/.../platform/OhosServices.kt` | `OhosAccountService`：`signIn()` 调 `pwInvokeSignIn()`；`pwOnAccountResult(code, id, nickname, message)` 是 ArkTS 回传入口（`@CName`） |
| `harmonyApp/entry/src/main/ets/pages/Index.ets` | `doSignIn()`：`new authentication.HuaweiIDProvider().createAuthorizationWithHuaweiIDRequest()` → `scopes = ['openid']` → `AuthenticationController.executeRequest()` → 成功调 `nativeApi.accountResult(1, openID, nickName, '')`，失败回传 `err.message` |
| `ui/settings/SettingsScreen.kt` | 「账号」分组：显示 `未登录 / 登录中… / 已登录（昵称）/ 登录失败 / 未接入`，右侧是「登录 / 退出」胶囊按钮 |

**前置条件（目前未配置，所以模拟器上点登录会显示「登录失败」）**：

1. AppGallery Connect 创建应用，得到 `client_id`，写入 `harmonyApp/entry/src/main/module.json5` 的 `metadata`；
2. 在 AGC 绑定应用签名证书指纹（DevEco 自动签名生成的证书即可）；
3. 真机（模拟器通常没有华为账号登录态）。

失败时不伪造登录态：`AccountState.Failed` 会把系统返回的 message 传给 UI，这是刻意设计。

## 2. 系统分享（Share Kit）

| 位置 | 内容 |
| --- | --- |
| `composeApp/src/commonMain/kotlin/com/asd/plume/platform/ShareService.kt` | `interface ShareService { fun share(title: String, text: String) }`；`NoopShareService` 供未接入平台使用 |
| `harmony/shared/src/ohosMain/.../platform/OhosServices.kt` | `OhosShareService.share()` 通过 `dlsym` 找到 C 侧 `pwInvokeShare` 并调用（Kotlin/Native 的外函数需要内部注解，直接 `dlsym` 更省事） |
| `harmonyApp/entry/src/main/ets/pages/Index.ets` | `doShare(title, text)`：`new systemShare.SharedData({ utd: PLAIN_TEXT, content, title })` → `new systemShare.ShareController(data).show(context, {...})` |
| `ui/wiki/WikiPageScreen.kt` | 顶栏「分享本页」：把标题 + 正文 + `#标签` 交给 `shareService` |

分享的内容是纯文本（页面标题 + Markdown 正文 + 标签）。后续要分享导出文件（`.md` / PDF）时，把 `SharedData` 换成 `utd: FILE` 并传文件 URI 即可，Kotlin 侧接口需要扩展成能传文件路径。

## 3. 返回键 / 侧滑返回（BUG 修复）

问题：进入笔记编辑页后，系统侧滑返回直接退出应用，而不是回到列表。

| 位置 | 内容 |
| --- | --- |
| `composeApp/src/commonMain/kotlin/com/asd/plume/navigation/BackDispatcher.kt` | `object BackDispatcher { register(handler: (() -> Boolean)?); handle(): Boolean }`，由 `App.kt` 在 `DisposableEffect` 里注册「能 pop 就 pop 并返回 true」 |
| `harmony/shared/src/ohosMain/.../BackBridge.kt` | `@CName("pwHandleBack") fun pwHandleBack(): Int`，返回 1 表示 Compose 已消费 |
| `harmonyApp/entry/src/main/cpp/napi_init.cpp` | `handleBack` 绑定到 `pwHandleBack` |
| `harmonyApp/entry/src/main/ets/pages/Index.ets` | ArkUI 页面生命周期 **`onBackPress(): boolean`**（注意不是 `onBackPressed`，写错名字系统就不认，会直接退出）→ `nativeApi.handleBack()` |

## 4. 知识网络右上角按钮对比度（BUG 修复）

- 原因：两个入口用 `IconAction` 默认 `tint = primary`，而头图背景是 `secondary → primary` 渐变，蓝底蓝字几乎看不见。
- 修复：`IconAction` 新增 `container: Color` 参数；`WikiHero` 里传 `tint = onSecondary` + `container = onSecondary.copy(alpha = 0.18f)`，形成半透明白色胶囊底。
- 注意：修复后必须重新 `publishDebugBinariesToHarmonyApp` + `assembleHap` 才能在设备上看到，否则跑的还是旧 `.so`。

## 验证

| 项 | 结果 |
| --- | --- |
| 返回键 | 编辑页 → Back → 回列表（不再退出）✅ |
| 按钮对比度 | 鸿蒙实机/模拟器上「图谱 / 体检」为浅色胶囊 + 白字，清晰可读 ✅ |
| 账号 | 点「登录」→ 系统 Account Kit 调用 → 回传失败信息，UI 显示「登录失败」✅（待 AGC 配置后为真实登录） |
| 分享 | 模拟器上系统分享面板正常弹出，含「华为分享 / 复制 / 打印 / 添加至中转站」✅ |
| 系统栏配色 | 浅色/深色主题下状态栏与底部手势条底色均与页面一致、图标明暗正确 ✅ |

## 桥接架构（为什么是这个形状）

```
Compose (Kotlin, commonMain)
   │  ShareService / AccountService 接口
   ▼
ohosMain (Kotlin/Native)
   │  dlsym("pwInvokeShare") / ("pwInvokeSignIn")
   │  @CName 导出 pwOnAccountResult / pwHandleBack / pwSetStorageDir
   ▼
napi_init.cpp (C++)
   │  napi_call_function 调用 ArkTS 注册的 JS 回调
   ▼
ArkTS (Index.ets)
   │  @kit.ShareKit / @kit.AccountKit
   ▼
系统分享面板 / 华为账号面板
```

选它而不是 akinterop（KSP + `@KNExport`）的原因：本项目只需要 5 个函数，akinterop 要额外引入 KSP、gradle 插件和 ArkTS 侧的 `arkts-ffi-converter`，维护面远大于收益。

## 系统栏与安全区（状态栏 / 底部手势条）

**问题**：重构后鸿蒙上出现「状态栏、底部手势条那条带子的颜色和页面不一致」——浅色主题下是白色、深色主题下仍是浅色。

**根因**（两层）：

1. Compose 侧没有处理 `WindowInsets`：7 个 `Scaffold` 都用默认 `contentWindowInsets`，根节点也没有背景 Box，系统栏那条带子由宿主窗口绘制（默认浅色），不跟随主题。
2. 宿主与 Kotlin 的桥断了：Kotlin 用 `dlsym(RTLD_DEFAULT, "pwInvokeSystemBar")` 找 napi 模块里的符号，但 napi 模块（libentry.so）是运行时 dlopen 的，符号默认不进全局作用域 → 找不到，主题变化传不到 ArkTS。

**修复**：

- Compose：`App.kt` 根节点外包 `Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))`，任何未被内容覆盖的区域都是主题色；新增 `platform/SystemBars`（expect/actual）把「当前是否深色」通知平台。
- 鸿蒙 ArkTS：`EntryAbility` 设 `setWindowLayoutFullScreen(true)`；`Index.ets` 的 `applySystemBar(dark)` 用 `window.setWindowSystemBarProperties` 把状态栏/导航栏底色设为 `#F7F8FC`（浅）/ `#0F1218`（深），图标色同步。
- 桥接改成「**C++ 反向注册函数指针**」：`Init` 时调用 Kotlin 的 `pwRegisterBridge(&BridgeShare, &BridgeSignIn, &BridgeSystemBar)`，Kotlin 直接调这些指针；C++ 内部用 `napi_create_threadsafe_function` 把调用切回 JS 线程（Compose 的 UI 线程直接 `napi_call_function` 会静默失败）。
- 底栏：`AppBottomBar` 内容加 `windowInsetsPadding(WindowInsets.navigationBars)`，底色仍铺满，文字不再被手势条压住。

**教训**：跨 .so 的 Kotlin → C++ 调用不要依赖 dlsym；要么反向注册函数指针，要么显式导出符号。napi 调用还必须回到 JS 线程。

## 接入清单：Share Kit 与 Push Kit

### Share Kit（系统分享，已接入）

| 项 | 是否需要 |
| --- | --- |
| module.json5 `requestPermissions` | **不需要**（`systemShare` 由系统面板代理，纯文本/图片分享无自定义权限） |
| AGC「开放能力」开通 | **不需要**（AppGallery Connect 不必勾选 Share Kit） |
| 签名 / 真机 | 需要（模拟器也能弹面板，但目标应用少） |
| 代码 | `import { systemShare } from '@kit.ShareKit'` + `SharedData` / `ShareController.show` |

当前实现：百科详情页「分享本页」→ 分享标题 + 正文纯文本。

### Push Kit（推送，尚未接入）

按华为官方「开发准备 → 开通推送服务与接入准备 → 获取 Push Token」整理：

| 类别 | 需要做的事 |
| --- | --- |
| AGC | ① 登录 AppGallery Connect → 开发与服务 → 选择项目/应用；② 「增长 > 推送服务 > 立即开通」（项目级，一次即可）；③ 设置**数据处理位置**（非 Wearable 设备固定中国境内） |
| 签名 / 能力 | DevEco「项目结构 → 签名配置」登录 AGC → 勾选「自动生成签名文件 + 关联已注册应用」→ 页底「开通开放能力」里勾选 **Push Kit** 并确认（该能力写入签名 Profile）。HarmonyOS NEXT Developer Beta2 起**无需**再配置公钥指纹与 Client ID |
| 端侧权限 | `ohos.permission.INTERNET`（上报 Token / 拉配置需要）；通知授权：`notificationManager.requestEnableNotification()` 运行时申请 |
| 场景化权益（可选） | 通知消息**自分类权益**（未申请时默认「资讯营销类」，每天仅 2 或 5 条）、语音播报、应用内通话权益；消息回执可在 AGC 开关 |
| 接收消息 | 需要消息接收 Ability（PushMessageAbility），并在 `module.json5` 的 abilities.skills 里加 `action.ohos.push.listener` |
| Token | `pushService.getToken()`（仅在 AGC 开通后返回），启动时取并上报到自己的服务端；变化用 `pushService.on('tokenUpdate')` |
| 服务端 | 用 AGC 的 Client ID / Secret 换 access token，调 Push API 下发 |

> Push Kit 对 Token 有权益校验：**没在 AGC 开通推送服务时 `getToken()` 拿不到 Token**，这是最常见的「本地调通但收不到推送」原因。

## 本地构建注意（签名材料留在本机，不入库、也不删）

DevEco Studio / hvigor 会把自动生成的签名配置写进两处：

- `harmonyApp/.sign/sign-config.json5`（已 `.gitignore`）
- `harmonyApp/build-profile.json5` 的 `signingConfig` + `signingConfigs`（含 `storePassword` / `keyPassword`）

处理约定（**签名信息不能提交，但也不能删**，否则 DevEco 需重新签名）：

1. 提交前确认没有把 `build-profile.json5` 的签名块带进 commit；
2. 用 `git update-index --skip-worktree harmonyApp/build-profile.json5` 让本地签名改动对 git 不可见（当前仓库已设置，`git ls-files -v` 显示 `S`）；
3. 以后确实要改这个文件（例如升级 `compatibleSdkVersion`）时，先
   `git update-index --no-skip-worktree harmonyApp/build-profile.json5`，
   改完提交，再重新设置 skip-worktree；
4. 构建产物：带签名时输出 `entry-default-signed.hap`，未签名时输出 `entry-default-unsigned.hap`；更换签名后装机要用 `hdc uninstall` 再装，否则报 `install sign info inconsistent`。

## 改了共享代码后，鸿蒙必须重新 publish 再打包

鸿蒙端不是直接编译 `commonMain`，而是把 Kotlin/Native 静态库 `libkn.so` 预编译进 `harmonyApp/entry/libs/<abi>/`。所以：

1. 改完 `composeApp/src/commonMain`（或 `harmony/shared/src`）后，**只跑 `compileKotlinOhosArm64` 不够**——那只是编译检查，不会更新装机用的 `.so`；
2. 必须依次执行
   - `cd harmony && gradlew.bat :shared:publishDebugBinariesToHarmonyApp`
   - `cd harmonyApp && hvigorw.bat assembleHap --mode module -p product=default -p buildMode=debug`
   - `hdc install -r entry/build/default/outputs/default/entry-default-unsigned.hap`
3. 判断是否真的更新了：比对 `harmonyApp/entry/libs/arm64-v8a/libkn.so` 的修改时间与最近一次 `publishDebugBinariesToHarmonyApp` 是否一致。

> 踩坑记录：2026-12-01 在 DevEco 里重打包过一次 HAP，但当时 `libkn.so` 还是 11-27 的版本（早于 3D 与 Markdown 功能），导致装机后「Markdown 编辑/预览不存在、找不到 3D 入口」——代码没丢，是包里是旧字节码。

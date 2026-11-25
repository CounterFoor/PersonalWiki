# 鸿蒙系统能力接入（华为账号 / 系统分享 / 返回键）

> 需求来源：用户反馈第 1、5、6、7 条——华为账号 SDK、Share Kit 文件分享、侧滑返回回首页（BUG）、知识网络按钮对比度（BUG）。

## 1. 账号（Account Kit）

| 位置 | 内容 |
| --- | --- |
| `composeApp/src/commonMain/kotlin/com/personalwiki/platform/AccountService.kt` | `data class AccountUser(id, nickname)`；`sealed interface AccountState { Unavailable / SignedOut / SigningIn / SignedIn(user) / Failed(message) }`；`interface AccountService { state: StateFlow<AccountState>; signIn(); signOut() }`；`UnavailableAccountService` 供其他平台使用 |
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
| `composeApp/src/commonMain/kotlin/com/personalwiki/platform/ShareService.kt` | `interface ShareService { fun share(title: String, text: String) }`；`NoopShareService` 供未接入平台使用 |
| `harmony/shared/src/ohosMain/.../platform/OhosServices.kt` | `OhosShareService.share()` 通过 `dlsym` 找到 C 侧 `pwInvokeShare` 并调用（Kotlin/Native 的外函数需要内部注解，直接 `dlsym` 更省事） |
| `harmonyApp/entry/src/main/ets/pages/Index.ets` | `doShare(title, text)`：`new systemShare.SharedData({ utd: PLAIN_TEXT, content, title })` → `new systemShare.ShareController(data).show(context, {...})` |
| `ui/wiki/WikiPageScreen.kt` | 顶栏「分享本页」：把标题 + 正文 + `#标签` 交给 `shareService` |

分享的内容是纯文本（页面标题 + Markdown 正文 + 标签）。后续要分享导出文件（`.md` / PDF）时，把 `SharedData` 换成 `utd: FILE` 并传文件 URI 即可，Kotlin 侧接口需要扩展成能传文件路径。

## 3. 返回键 / 侧滑返回（BUG 修复）

问题：进入笔记编辑页后，系统侧滑返回直接退出应用，而不是回到列表。

| 位置 | 内容 |
| --- | --- |
| `composeApp/src/commonMain/kotlin/com/personalwiki/navigation/BackDispatcher.kt` | `object BackDispatcher { register(handler: (() -> Boolean)?); handle(): Boolean }`，由 `App.kt` 在 `DisposableEffect` 里注册「能 pop 就 pop 并返回 true」 |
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
| 分享 | 传参链路已通（Kotlin → C++ → ArkTS），模拟器上系统分享面板未弹出（缺少分享服务），需真机验证 ⏳ |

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

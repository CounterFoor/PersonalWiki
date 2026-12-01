# 鸿蒙端插入图片

## 目标

鸿蒙手机上也应该能「插入图片」：点按钮 → 系统相册选图 → 图片复制进应用沙箱 → 正文里写 `![alt](image://<id>)`，重开笔记仍然能看到。此前鸿蒙端是 `UnsupportedImageStore`，按钮提示「暂不支持」。

## 用户可见行为

- 鸿蒙端编辑器里的「+ 插入图片」可点：拉起系统相册（单图）；选完后正文光标处出现图片引用，并 toast「已插入图片」。
- 取消选择：什么都不发生。读取失败：toast「选择图片失败：<原因>」。
- 预览里图片正常显示；删掉应用即随沙箱一起清除。

## 代码设计

三层，全部复用现有桥接（C++ 反向注册函数指针 + threadsafe function）：

| 层 | 文件 | 职责 |
| --- | --- | --- |
| Compose | `harmony/shared/src/ohosMain/kotlin/com/asd/plume/image/ImageStore.ohos.kt` | `OhosImageStore`（`filesDir/images/` 读写）、`rememberImagePicker` 调用 `invokeImagePickSink()`、`@CName("pwOnImagePicked")` 收结果 |
| 存储 | `harmony/shared/src/ohosMain/kotlin/com/asd/plume/data/OhosStorage.kt` | 新增 `rootDir / ensureSubDir / writeBytes / readBytes / removeFile / fileExists` |
| 桥接 | `harmony/shared/src/ohosMain/kotlin/com/asd/plume/platform/OhosBridge.kt` | `pwRegisterBridge` 增加第 4 个参数 `imagePick`，新增 `invokeImagePickSink()` |
| C++ | `harmonyApp/entry/src/main/cpp/napi_init.cpp` | `BridgeImagePick`、`setImagePickHandler`、`imagePicked`，并把 `pwOnImagePicked` 转发给 Kotlin |
| ArkTS | `harmonyApp/entry/src/main/ets/pages/Index.ets` | `doPickImage()`：`photoAccessHelper.PhotoViewPicker` → `fs.copyFileSync(fd, dest)` → `imagePicked(1, name, dest)` |

## 数据流

1. Compose：`onInsertImage` → `invokeImagePickSink()` → `napi_call_threadsafe_function`（回到 JS 线程）。
2. ArkTS：`doPickImage()` 选图、复制进 `filesDir/images/picked-<ts>.bin`，回调 `nativeApi.imagePicked(1, name, dest)`。
3. C++：`ImagePicked` → `pwOnImagePicked(code, name, dest)`。
4. Kotlin：`pwOnImagePicked` 用 `OhosStorage.readBytes(dest)` 读回字节 → `ImagePickResult.Picked` → 编辑器 `MarkdownImageService.import`（落盘为 `img-<ts>-<name>`）→ 正文插入 `image://<id>`。

## 边界

- 同一时刻只支持一个选择器（`pendingPick` 单槽）。
- 相册 uri 只用于本次复制，不作为长期引用；图片本体不进数据库。
- 平台未实现时不注册 sink：`invokeImagePickSink()` 返回 false，UI 提示「当前设备暂不支持从相册选图」。

## 验证

- `harmony/gradlew.bat :shared:publishDebugBinariesToHarmonyApp`（会重新生成 `libkn_api.h`，其中含 `pwOnImagePicked` 声明）。
- `hvigorw assembleHap --mode module -p product=default -p buildMode=debug` → `hdc install -r <signed.hap>`。
- 真机/模拟器：打开笔记 → 插入图片 → 选择一张相册图 → 正文出现 `![...](image://img-...)`，预览可见。

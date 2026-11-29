# 特性设计：Markdown 编辑、预览与插入图片

## 目标

让笔记从「纯文本便签」升级为「能在端侧写、能直接看」的 Markdown 文档：编辑页支持 Markdown 语法与「编辑 / 预览」切换，预览把标题、列表、引用、代码块、表格、加粗斜体、链接、任务列表渲染成富文本；并提供「插入图片」入口，把图片复制进应用数据目录、在正文里留下 `![alt](image://<id>)` 引用，之后（含重启后）都能读回显示。

不引入跨平台不兼容的第三方渲染库：解析、渲染、图片存储全部落在 `commonMain` 的手写实现 + expect/actual 平台壳上。

## 用户可见行为

- **编辑 / 预览切换**：编辑页顶部有「编辑」「预览」两个切换项；标题与标签沿用原笔记模型（标题必填、标签逗号分隔），切换不丢未保存内容。
- **预览**：标题、段落、无序 / 有序 / 任务列表（☐ / ☑）、引用、代码块（带语言标签）、表格、`**加粗**`、`*斜体*` / `_斜体_`、`` `行内代码` ``、`[链接](url)`、`![alt](image://id)` 图片；无内容时提示「还没有内容」。
- **插入图片**：
  - 桌面（Windows/macOS/Linux）：系统文件选择器，选中 png/jpg/jpeg/gif/webp/bmp 后复制到 `~/.plume/images/<id>`，正文插入引用；
  - Android：系统文档选择器（`OpenDocument`），复制到 `filesDir/images/<id>`；
  - iOS / 鸿蒙：按钮可见但点击后提示「iOS/鸿蒙端暂不支持插入图片，可先在桌面端添加」，不伪造能力；
  - 插入位置为当前光标（有选区则替换选区），引用独占一行；成功后提示「已插入图片」，失败提示具体原因（图片内容为空 / 图片写入失败）。
- **重启后仍在**：图片按 id 存于应用数据目录，正文只存引用；重新打开笔记、预览、重启应用后都能读回同一张图。
- **删除笔记**：只删笔记记录，不删图片文件（图片可能被其他笔记引用）；缺失图片在预览中显示「图片已丢失（id）」占位而不是崩溃。

## 代码设计

| 文件 | 职责 |
| --- | --- |
| `composeApp/src/commonMain/kotlin/com/asd/plume/markdown/MarkdownModel.kt` | 纯解析层：`MdBlock` / `MdInline`、`parseBlocks(body)`、`parseInline(raw)`、`stripInlineLinks`、`renderCitations` |
| `composeApp/src/commonMain/kotlin/com/asd/plume/markdown/MarkdownEditing.kt` | 插入片段时的文本/光标计算 `MarkdownEditing.insertBlock(...)` |
| `composeApp/src/commonMain/kotlin/com/asd/plume/image/MarkdownImages.kt` | `image://<id>` 引用的解析、校验、格式化，id 生成（时间戳 + 安全文件名）与路径拼装 |
| `composeApp/src/commonMain/kotlin/com/asd/plume/image/ImageStore.kt` | `ImageStore` 契约、`UnsupportedImageStore`、`ImagePickResult`、`ImagePickerLauncher`、expect `rememberImageStore()` / `rememberImagePicker(...)` |
| `composeApp/src/commonMain/kotlin/com/asd/plume/image/MarkdownImageService.kt` | 把「文件名 + 字节」变成 `(id, markdown)`，统一失败语义 |
| `composeApp/src/commonMain/kotlin/com/asd/plume/ui/wiki/MarkdownBody.kt` | 富文本渲染：块级 + 行内，图片块异步解码为 `ImageBitmap` |
| `composeApp/src/commonMain/kotlin/com/asd/plume/ui/note/NoteEditorScreen.kt` | 编辑 / 预览切换、插入图片按钮、Snackbar 反馈、保存时写入 `content.text` |
| `composeApp/src/commonMain/kotlin/com/asd/plume/ui/wiki/WikiPageScreen.kt` | 维基页复用 `MarkdownBody(..., imageStore = rememberImageStore())` |
| `composeApp/src/desktopMain/kotlin/com/asd/plume/image/ImageStore.desktop.kt` | actual：`DesktopImageStore(~/.plume/images)` + AWT `FileDialog` |
| `composeApp/src/androidMain/kotlin/com/asd/plume/image/ImageStore.android.kt` | actual：`AndroidImageStore(filesDir/images)` + `ActivityResultContracts.OpenDocument` |
| `composeApp/src/iosMain/kotlin/com/asd/plume/image/ImageStore.ios.kt` | actual：不支持实现 + 诚实提示 |
| `harmony/shared/src/ohosMain/kotlin/com/asd/plume/image/ImageStore.ohos.kt` | actual：同上（鸿蒙独立 Gradle 工程） |

```kotlin
interface ImageStore {
    val isSupported: Boolean
    suspend fun save(fileName: String, bytes: ByteArray): String? // 返回图片 id
    suspend fun load(id: String): ByteArray?
    suspend fun delete(id: String)
    suspend fun exists(id: String): Boolean
}

sealed interface ImagePickResult {
    data class Picked(val fileName: String, val bytes: ByteArray) : ImagePickResult
    data object Cancelled : ImagePickResult
    data class Unsupported(val message: String) : ImagePickResult
    data class Failed(val message: String) : ImagePickResult
}

@Composable expect fun rememberImageStore(): ImageStore
@Composable expect fun rememberImagePicker(onResult: (ImagePickResult) -> Unit): ImagePickerLauncher

@Composable
fun MarkdownBody(body: String, modifier: Modifier = Modifier, imageStore: ImageStore? = null)
```

- **解析与渲染分离**：`parseBlocks` / `parseInline` 是纯函数（无 Compose 依赖），可直接单测；`MarkdownBody` 只负责把解析结果映射成 Compose 组件。
- **图片引用必须独占一行**：整行严格匹配 `![alt](image://<id>)` 才作为图片块；行内出现时降级为文本 + 🖼 标记，避免把普通链接误判成图片。
- **id 规则**：`^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$`，拒绝 `..`、`/`、`\`，因此 `resolvePath` 天然防路径穿越；文件名先转 ASCII 安全串，不保留中文（正文里的 alt 保留可读文字）。
- **图片存放在应用数据目录、不写数据库 BLOB**：笔记表结构不变，body 仍是文本；图片可被多笔记共享，删除笔记不级联删图。

## 数据流

```
选择图片 ──▶ ImagePickerResult.Picked(fileName, bytes)
                    │
                    ▼
        MarkdownImageService.import(fileName, bytes)
                    │  ImageStore.save → id
                    ▼
   MarkdownImages.format(id, alt) = "![alt](image://<id>)"
                    │
                    ▼
MarkdownEditing.insertBlock(text, selStart, selEnd, snippet)
                    │
                    ▼
        NoteEditorScreen.content (TextFieldValue) ──保存──▶ Note.content
                    │
                    ▼
预览：MarkdownBody ──parseBlocks──▶ MdBlock.Image(id, alt)
                    │  LaunchedEffect(id) → ImageStore.load(id)
                    ▼
        ByteArray.decodeToImageBitmap() ──▶ Image(bitmap)
```

## 边界与未实现

- **插入图片**：iOS / 鸿蒙暂不支持（无系统选择器接入），按钮给出诚实提示；桌面 / Android 已可用。
- **显示图片**：iOS / 鸿蒙的 `ImageStore` 为不支持实现，预览会提示「当前平台暂不支持显示本地图片」；桌面 / Android 正常显示。
- 图片仅按原尺寸等比缩放显示（最大宽度撑满正文），无缩放/对齐/图注编辑。
- 不支持粘贴图片、拖拽图片、拍摄导入。
- 链接渲染为带下划线的强调文本，未接系统浏览器跳转。
- 表格不支持列对齐、跨行合并；HTML 标签不解析。
- 删除笔记不删图片文件；删除正文里的图片引用也不删文件——孤儿图片清理留作后续（可按 `MarkdownImages.referencesIn` 扫描全库后清理）。

## 验证方式

- 单测（commonTest）：
  - `MarkdownParserTest`：图片块 / 空 alt / 非法 id 降级 / 行内图片 / 任务列表图标 / 表格（去分隔行）/ 标题+引用+代码块 / 加粗斜体行内代码链接 / 引用标记；
  - `MarkdownImagesTest`：严格整行解析、id 校验（拒绝 `..`、目录分隔符）、格式化往返、正文引用扫描、文件名清洗、id 生成与去重、路径拼装；
  - `MarkdownEditingTest`：空文档 / 段落后 / 已有换行 / 文本中间 / 替换选区 / 越界选择 / 空白片段拒绝；
  - `ImageStoreContractTest`：假实现覆盖保存-读回-删除、重名不覆盖、服务层导入/自定义 alt/空内容/写入失败/平台不支持。
- 单测（desktopTest）：`DesktopImageStoreTest` 用真实临时目录验证落盘、换实例读回（模拟重启）、重名去重、路径穿越拒绝、空文件拒绝、删除。
- 集成用例（desktopTest）：`MarkdownDesktopFlowTest` 用真实 SQLDelight 文件库跑完整链路——新建笔记 → 插入 png（`MarkdownImageService`）→ 正文写入引用（`MarkdownEditing`）→ 换容器/Store 实例模拟重启后按 `image://<id>` 读回同一份字节 → 用 Compose 离屏渲染把「编辑」「预览」画成截图并断言非纯色。截图产物：`docs/screenshots/desktop-markdown-editor.png`（编辑/预览切换 + 插入图片入口）、`docs/screenshots/desktop-markdown-preview.png`（富文本 + 图片 + 任务列表 + 表格）。
- 手工（桌面）：新建笔记 → 输入 Markdown → 插入 png → 预览看到图片 → 重启应用后仍在（需有可交互桌面；本机当前会话禁止注入鼠标键盘，改用上面的集成用例 + 离屏渲染取证）。
- 编译：`:composeApp:desktopTest`、`:androidApp:assembleDebug`、`harmony/:shared:compileKotlinOhosArm64`。

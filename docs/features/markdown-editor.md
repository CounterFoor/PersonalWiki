# 特性设计：端侧 Markdown 编辑、渲染与插入图片

## 目标

让笔记从「纯文本便签」升级为「能在端侧写、能直接看」的 Markdown 文档：

1. **编辑**：编辑页保留原有的标题 / 标签 / 正文模型，正文支持 Markdown 语法，顶部可切「编辑 / 预览」；
2. **渲染**：预览把标题、列表（含任务字形）、引用、代码块、表格、脚注引用、加粗斜体、行内代码、链接渲染成富文本；
3. **插入图片**：图片复制进应用数据目录，正文留下 `![alt](image://<id>)` 引用，之后（含重启后）都能读回显示。

约束：**不引入第三方 Markdown / 图片加载库**（CMP 跨四端，任何 WebView 或平台专属依赖都会破坏鸿蒙与 iOS 的共享构建）。
解析、渲染、图片存储全部落在 `commonMain` 的手写实现 + `expect/actual` 平台壳上。

## 用户可见行为

### 编辑页

- 顶栏：返回、「编辑 / 预览」分段控件、删除（仅编辑已有笔记时出现）、保存；
  标题为空或笔记尚未载入时保存禁用。标题文案为「新建笔记」/「编辑笔记」。
- 正文区顺序：标题（`headlineMedium` 加粗、无边框输入，空时显示占位「标题」）→ 标签输入（占位「标签，用逗号分隔（例如 方法, 笔记法）」）→ 工具行
  （「插入图片」按钮 + 提示「Markdown · 图片会复制到应用数据目录」，平台不支持时改成「Markdown · 当前平台暂不支持插入图片」）→ 正文多行输入
  （占位「从这里开始写… / 支持 Markdown，「插入图片」可添加本地图片。」）。
- 底栏：字数（`content.text.length`）+ 状态「尚未保存」/「已载入本地数据库」。
- 切换编辑 / 预览不丢未保存内容（同一个 `TextFieldValue` 与 `mode` 状态）。

### 预览

- 标题与标签以只读样式呈现，正文交给 `MarkdownBody` 渲染。
- 正文为空时显示「还没有内容，切回「编辑」开始写。」。
- 图片块异步读取并解码，加载中显示「图片加载中…」，失败显示具体占位（见下）。

### 插入图片（平台能力）

| 平台 | 行为 |
| --- | --- |
| Desktop（Windows / macOS / Linux） | 打开 AWT `FileDialog`，文件名过滤 .png/.jpg/.jpeg/.webp/.gif/.bmp；字节写入 `~/.plume/images/<id>`，正文插入引用 |
| Android | 系统文档选择器（`ActivityResultContracts.OpenDocument` + `image/*`，SAF 不需要存储权限）；写入 `filesDir/images/<id>` |
| iOS | 按钮可见，点击后提示「iOS 端暂不支持插入图片，可先在桌面端添加」，不伪造能力 |
| HarmonyOS | 按钮可见，点击后提示「鸿蒙端暂不支持插入图片，可先在桌面端添加」 |

- 插入位置为**当前光标**（有选区则替换选区），引用**独占一行**（前后自动补空行）；插入后自动切回「编辑」并提示「已插入图片」。
- 失败提示：图片内容为空 → 「图片导入失败：图片内容为空」；写入失败 → 「图片导入失败：图片写入失败」；
  选择器本身失败 → 「选择图片失败：…」；用户取消不提示。
- 插入中按钮文字变为「正在插入…」并禁用，避免重复点击。

### 显示与持久化

- 图片按 id 存于应用数据目录，正文只存引用；重新打开笔记、预览、重启应用后都能读回同一张图。
- 占位文案：平台不支持 → 「当前平台暂不支持显示本地图片」；文件缺失 → 「图片已丢失（id）」；
  字节无法解码 → 「图片无法解码（id）」；未传 `imageStore`（如旧调用点）→ 「未接入图片仓库」。
- 删除笔记只删笔记记录，**不删图片文件**（同一个 id 可能被多条笔记引用）。

## 语法矩阵

解析入口 `parseBlocks(body)` / `parseInline(raw)`（`composeApp/src/commonMain/kotlin/com/asd/plume/markdown/MarkdownModel.kt`），
渲染入口 `MarkdownBody`（`.../ui/wiki/MarkdownBody.kt`）。下表逐条对应实现与单测：

| 语法 | 解析结果 | 渲染 | 备注 |
| --- | --- | --- | --- |
| `# 标题`、`## 标题` | `MdBlock.Heading(level = 2)` | `titleMedium` + `SemiBold`，上间距 12dp | 页面标题由外层 UI 提供，故 H1 折成 H2，避免正文出现两个"一级标题" |
| `### 标题` | `MdBlock.Heading(level = 3)` | `titleSmall` + `SemiBold`，上间距 6dp | 只有三级，更深的 `####` 按普通段落处理 |
| 普通行 | `MdBlock.Paragraph` | `bodyMedium` + 行内样式 | 连续多行各自成段（不合并硬换行） |
| `- 文本`、`* 文本` | `MdBlock.Bullet(glyph = null)` | 行首「•」+ 正文 | 不支持嵌套层级，缩进列表也按同级渲染 |
| `- [ ]` / `- [~]` / `- [x]` / `- [X]` / `- [!]` | `MdBlock.Bullet(glyph = ☐ / ◐ / ☑ / ⚠)` | glyph 列 + 去掉前缀的正文 | 任务列表；`[~]` 与 `[!]` 是羽记自定义的"进行中 / 重要" |
| `1. 文本` | `MdBlock.Bullet(glyph = "1.")`，`text` 仍含 `1. ` 前缀 | 行首 glyph + 正文 | **已知瑕疵**：序号会渲染两次（`1.  1. 文本`）；无单测覆盖，修法是在解析时 `removePrefix(glyph)` |
| `> 引用` | `MdBlock.Quote` | `bodyMedium` + `onSurfaceVariant`（不画左侧竖线） | 引用内的行内样式照样解析 |
| ` ```lang ` … ` ``` ` | `MdBlock.Code(language, text)` | `surfaceVariant` 圆角块 + `labelSmall` 语言标签 + 等宽正文 | `mermaid` 代码块的语言标签显示为「关系图（mermaid）」（不真正画图） |
| `\| a \| b \|` 表格 | `MdBlock.Table(rows)` | 圆角块内逐行 Row；首行 `SemiBold`、首列权重 1.2 | 全 `-`/`:` 的分隔行被丢弃；不解析列对齐与合并 |
| 独立一行 `![alt](image://id)` | `MdBlock.Image(id, alt)` | 异步 `ImageStore.load` + `decodeToImageBitmap`，`ContentScale.FillWidth` | 整行严格匹配才算图片块；行内出现时降级 |
| 脚注引用 `[^n]` | 文本中的 `[n]` | 普通文本 | `renderCitations` 把 `[^n]` 渲染成 `[n]`，与 llmwiki 页面的脚注语义一致 |
| 脚注定义 `[^n]: …`、`- [^n] …` | 丢弃（不产生块） | — | 定义属于元数据，不在正文露出 |
| `**粗体**` | `MdInline.Bold` | `SemiBold` | 正则顺序在斜体之前，避免 `**x**` 被当成两段斜体 |
| `*斜体*`、`_斜体_` | `MdInline.Italic` | `Italic` | 下划线斜体不跨 `_` |
| `` `行内代码` `` | `MdInline.Code` | 等宽字体 | — |
| `[文字](url)` | `MdInline.Link(label, target)` | `primary` 色 + 下划线 | 只显示 label，**不接系统浏览器跳转**，`target` 仅保留 |
| 段落里的 `![alt](image://id)` | `MdInline.InlineImage(id, alt)` | 文本「🖼 alt」 | 行内不画图，避免撑坏段落排版 |
| 段落里非法图片（如 `image://../x` 或非 `image://`） | `MdInline.Plain("🖼 alt")` | 纯文本「🖼 alt」 | 非法 id 不发起读取 |
| 裸 HTML（`<div>` 等） | `MdBlock.Paragraph` 原文 | 原样显示标签文本 | 不解析 HTML |

## 代码设计

| 文件 | 职责 |
| --- | --- |
| `composeApp/src/commonMain/kotlin/com/asd/plume/markdown/MarkdownModel.kt` | 纯解析层：`MdBlock` / `MdInline`、`mdBlocks(body)`、`parseBlocks`、`parseInline`、`stripInlineLinks`、`renderCitations` |
| `composeApp/src/commonMain/kotlin/com/asd/plume/markdown/MarkdownEditing.kt` | 插入片段时的文本 / 光标计算 `MarkdownEditing.insertBlock(...)`、`MarkdownTextEdit` |
| `composeApp/src/commonMain/kotlin/com/asd/plume/image/MarkdownImages.kt` | `image://<id>` 引用的解析、校验、格式化，id 生成去重、文件名净化、路径拼装 |
| `composeApp/src/commonMain/kotlin/com/asd/plume/image/ImageStore.kt` | `ImageStore` 契约、`UnsupportedImageStore`、`ImagePickResult`、`ImagePickerLauncher`、expect `rememberImageStore()` / `rememberImagePicker(...)` |
| `composeApp/src/commonMain/kotlin/com/asd/plume/image/MarkdownImageService.kt` | 「选择结果 + 字节」→ `(id, markdown)`，统一失败语义 |
| `composeApp/src/commonMain/kotlin/com/asd/plume/ui/wiki/MarkdownBody.kt` | 富文本渲染：块级 + 行内，图片块异步解码为 `ImageBitmap` |
| `composeApp/src/commonMain/kotlin/com/asd/plume/ui/note/NoteEditorScreen.kt` | 编辑 / 预览切换、插入图片按钮、Snackbar 反馈、保存写入 `content.text` |
| `composeApp/src/commonMain/kotlin/com/asd/plume/ui/wiki/WikiPageScreen.kt` | 维基页复用 `MarkdownBody(body = ..., imageStore = rememberImageStore())` |
| `composeApp/src/desktopMain/kotlin/com/asd/plume/image/ImageStore.desktop.kt` | actual：`DesktopImageStore(~/.plume/images)` + AWT `FileDialog` |
| `composeApp/src/androidMain/kotlin/com/asd/plume/image/ImageStore.android.kt` | actual：`AndroidImageStore(filesDir/images)` + `ActivityResultContracts.OpenDocument` |
| `composeApp/src/iosMain/kotlin/com/asd/plume/image/ImageStore.ios.kt` | actual：`UnsupportedImageStore` + 诚实提示 |
| `harmony/shared/src/ohosMain/kotlin/com/asd/plume/image/ImageStore.ohos.kt` | actual：同上（鸿蒙独立 Gradle 工程，源码目录指向同一份 `commonMain`） |

### 图片契约

```kotlin
// composeApp/src/commonMain/kotlin/com/asd/plume/image/ImageStore.kt
interface ImageStore {
    val isSupported: Boolean
    suspend fun save(fileName: String, bytes: ByteArray): String?  // 返回图片 id；失败 null
    suspend fun load(id: String): ByteArray?
    suspend fun delete(id: String)
    suspend fun exists(id: String): Boolean
}

object UnsupportedImageStore : ImageStore { /* isSupported = false，其余空实现 */ }

sealed interface ImagePickResult {
    data class Picked(val fileName: String, val bytes: ByteArray) : ImagePickResult
    data object Cancelled : ImagePickResult
    data class Unsupported(val message: String) : ImagePickResult
    data class Failed(val message: String) : ImagePickResult
}

class ImagePickerLauncher(val isSupported: Boolean, private val launchImpl: () -> Unit) {
    fun launch() = launchImpl()
}

@Composable expect fun rememberImageStore(): ImageStore
@Composable expect fun rememberImagePicker(onResult: (ImagePickResult) -> Unit): ImagePickerLauncher
```

```kotlin
// composeApp/src/commonMain/kotlin/com/asd/plume/image/MarkdownImageService.kt
sealed interface ImageImportResult {
    data class Imported(val id: String, val markdown: String) : ImageImportResult
    data object Unsupported : ImageImportResult
    data class Failed(val message: String) : ImageImportResult
}

class MarkdownImageService(private val store: ImageStore) {
    suspend fun import(fileName: String, bytes: ByteArray, alt: String? = null): ImageImportResult
    suspend fun load(id: String): ByteArray?
}
```

```kotlin
// composeApp/src/commonMain/kotlin/com/asd/plume/markdown/MarkdownEditing.kt
data class MarkdownTextEdit(val text: String, val cursor: Int)

object MarkdownEditing {
    fun insertBlock(text: String, selectionStart: Int, selectionEnd: Int, snippet: String): MarkdownTextEdit
}

// composeApp/src/commonMain/kotlin/com/asd/plume/ui/wiki/MarkdownBody.kt
@Composable
fun MarkdownBody(body: String, modifier: Modifier = Modifier, imageStore: ImageStore? = null)
```

**契约语义**（`ImageStoreContractTest` 用假实现固化）：

- `save` 返回 id，调用方把 id 写进正文；返回 `null` 一律视为失败（空字节 / 建目录失败 / 写文件异常）。
- `load` 对不存在的 id 返回 `null`（不是抛异常）；实现内部还要再校验一次 id。
- `delete` 幂等：删不存在的东西不报错。
- `isSupported = false` 的实现（iOS / 鸿蒙）必须配 `Unsupported` 回调，让 UI 能给出具体提示，而不是静默失败。

### 各平台实现

| 平台 | 实现类 | 落盘目录 | 选择器 | 能力 |
| --- | --- | --- | --- | --- |
| Desktop | `DesktopImageStore(baseDir: File = defaultImagesDir())` | `File(System.getProperty("user.home"), ".plume/images")` | AWT `FileDialog`（`FilenameFilter = MarkdownImages.isSupportedImage`） | 插入 ✅ / 显示 ✅ |
| Android | `AndroidImageStore(baseDir: File)` | `File(context.filesDir, "images")`（应用私有，卸载即清） | `ActivityResultContracts.OpenDocument` + `arrayOf("image/*")` | 插入 ✅ / 显示 ✅ |
| iOS | `UnsupportedImageStore` | — | `Unsupported("iOS 端暂不支持插入图片，可先在桌面端添加")` | 插入 ⏳ / 显示占位 |
| HarmonyOS | `UnsupportedImageStore` | — | `Unsupported("鸿蒙端暂不支持插入图片，可先在桌面端添加")` | 插入 ⏳ / 显示占位 |

- Desktop / Android 的 `save` 都用 `MarkdownImages.newId(System.currentTimeMillis(), fileName)` +
  `MarkdownImages.nextAvailableId(candidate) { File(baseDir, it).exists() }` 生成**不冲突**的 id（重名追加 `-2` / `-3`）。
- `resolve(id)` 先 `MarkdownImages.isValidId(id)`，再用 `MarkdownImages.resolvePath(baseDir.path, id)` 拼路径，因此 `..` / `/` / `\` 都进不来。
- iOS 后续可接 `PHPickerViewController` / `NSDocumentPicker`；鸿蒙后续可接 `PhotoAccessHelper` / `DocumentViewPicker`
  （两端源码里都写了 TODO 注释，尚未实现）。

### 引用与 id 规则

```kotlin
object MarkdownImages {
    const val SCHEME = "image://"
    val supportedExtensions = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")
    fun parseReference(line: String): MarkdownImageRef?   // 整行严格匹配
    fun referencesIn(text: String): List<MarkdownImageRef>
    fun idsIn(text: String): List<String>                 // 去重，供孤儿图片清理用
    fun format(id: String, alt: String): String           // "![alt](image://id)"
    fun isValidId(id: String): Boolean                    // ^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$ 且不含 ".."
    fun isSupportedImage(fileName: String): Boolean
    fun sanitizeFileName(rawName: String): String         // 去目录、非 ASCII → '-'、扩展名白名单、截 48
    fun newId(timestampMillis: Long, fileName: String): String
    fun nextAvailableId(baseId: String, taken: (String) -> Boolean): String
    fun resolvePath(baseDir: String, id: String): String  // "$baseDir/$id"
}
```

- **图片引用必须独占一行**：`STRICT_LINE` 整行匹配 `![alt](image://<id>)` 且 id 合法才算图片块；
  否则按普通段落解析——防止把普通链接或正文里的感叹号误判成图片。
- **id 规则**：`^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$`，拒绝 `..`、`/`、`\`，长度 ≤ 128。
  因此 id 既不能越出图片目录，也不会和文件名规则打架。
- **文件名先净化成 ASCII 安全串**（中文不保留，正文的 alt 保留可读文字），避免 Windows / 鸿蒙文件系统的编码差异。
- **图片不写数据库 BLOB**：笔记表结构不变，body 仍是文本；图片可被多笔记共享，删笔记不级联删图。

### 解析 / 渲染 / 编辑的分层

- `parseBlocks` / `parseInline` 是**纯函数**（无 Compose 依赖），可直接单测；`MarkdownBody` 只负责把解析结果映射成 Compose 组件。
- `MarkdownEditing.insertBlock` 只做文本与光标计算（纯函数），不碰 UI 状态；`NoteEditorScreen` 拿到 `MarkdownTextEdit` 后
  转成 `TextFieldValue(edit.text, TextRange(edit.cursor))`。
- `MarkdownImageService` 把「选择结果」与「存储失败」收敛成 `ImageImportResult`，UI 只做文案映射。

## 数据流

```
用户点「插入图片」
        │
        ▼
rememberImagePicker(onResult) ──▶ ImagePickResult
        │  Picked(fileName, bytes) / Cancelled / Unsupported / Failed
        ▼
MarkdownImageService.import(fileName, bytes, alt = null)
        │
        ├─ Unsupported ──▶ 提示「当前平台暂不支持插入图片」
        ├─ Failed(…)  ──▶ 提示「图片导入失败：…」
        └─ Imported(id, markdown)
                 │  ImageStore.save → 落盘 $baseDir/<id>
                 │  MarkdownImages.format(id, alt) = "![alt](image://<id>)"
                 ▼
MarkdownEditing.insertBlock(text, selStart, selEnd, snippet)
        │  前后补空行 + 光标落在引用之后
        ▼
NoteEditorScreen.content (TextFieldValue) ──保存──▶ Note.content（纯文本）
        │
        ▼
预览 / 维基页：MarkdownBody(body, imageStore)
        │  parseBlocks ──▶ MdBlock.Image(id, alt)
        │  LaunchedEffect(id) → ImageStore.load(id) → decodeToImageBitmap()
        ▼
     Image(bitmap)  // 或占位：平台不支持 / 图片已丢失 / 无法解码 / 加载中
```

## 边界与未实现

- **平台能力不齐**：iOS / 鸿蒙只能看不能插（`UnsupportedImageStore` + 诚实提示）；Android 选择器只做过编译与单测，
  **没有在真机 / 模拟器实例上点过系统选择器**。
- **图片显示**：iOS / 鸿蒙预览会提示「当前平台暂不支持显示本地图片」；桌面 / Android 正常。
- **孤儿图片不清理**：删除笔记、删除正文引用都不删文件；`MarkdownImages.idsIn(text)` 已经留好扫描入口，
  清理任务需要遍历全部笔记/页面正文求差集，**尚未实现**。
- **有序列表序号重复**：`1. ` 被解析成 `Bullet(text = "1. …", glyph = "1.")`，渲染时前缀出现两次（见语法矩阵），
  目前无单测覆盖，属待修实现瑕疵。
- 图片仅按原尺寸等比缩放（`ContentScale.FillWidth`），无缩放 / 对齐 / 图注编辑；不支持粘贴、拖拽、拍照导入。
- 链接只做样式，不跳转系统浏览器；表格不支持列对齐 / 跨行合并；HTML 不解析；嵌套列表不解析层级。
- 不支持 Markdown 表格之外的富文本（如高亮、下划线、删除线）；脚注定义不解析为脚注区（页面正文里由外层负责）。
- 编辑页没有工具栏（加粗按钮、标题按钮等），语法靠手写；预览与编辑不并排（窄屏单栏）。
- 图片目录随应用卸载被清（Android `filesDir`）；桌面 `~/.plume/images` 不随笔记库删除。

## 验证方式

### 测试清单

| 测试类（源集） | 用例 | 覆盖 |
| --- | --- | --- |
| `MarkdownParserTest`（commonTest） | `parsesStandaloneImageReference`、`parsesImageReferenceWithEmptyAlt`、`rejectsInvalidImageIdAsImageBlock`、`keepsInlineImageInsideParagraphAndDegradesToText`、`parsesTaskListGlyphs`、`parsesTableAndDropsSeparatorRow`、`parsesHeadingQuoteAndCodeBlock`、`parsesInlineBoldItalicCodeAndLink`、`parsesUnderscoreItalicAndLeavesPlainText`、`citationMarkersBecomeReadableText` | 块级：图片块 / 空 alt / 非法 id 退回段落 / 行内图片降级 / 任务字形 / 表格去分隔行 / 标题+引用+代码块；行内：粗体、斜体（星号与下划线）、行内代码、链接；脚注标记 |
| `MarkdownImagesTest`（commonTest） | `parsesStrictLineReference`、`doesNotTreatInlineReferenceAsWholeLine`、`validatesImageIds`、`formatsAndRoundTripsReference`、`formatRejectsInvalidId`、`findsReferencesInBody`、`sanitizesFileNames`、`newIdIsDeterministic`、`nextAvailableIdAppendsCounter`、`resolvesPathUnderBaseDirectory`、`recognizesSupportedImageExtensions` | 引用解析（整行 vs 行内）、id 校验（含 `..` 与目录分隔符）、格式化往返、正文扫描、文件名净化、id 生成与去重、路径拼装、扩展名白名单 |
| `MarkdownEditingTest`（commonTest） | `insertsIntoEmptyDocument`、`insertsAfterParagraphWithBlankLine`、`insertsWhenTextAlreadyEndsWithSingleNewline`、`insertsInMiddleOfText`、`replacesSelectedText`、`coercesOutOfRangeSelection`、`rejectsBlankSnippet` | 插入位置（空文档 / 段落后 / 已有换行 / 文本中间）、选区替换、越界选择钳制、空白片段拒绝 |
| `ImageStoreContractTest`（commonTest） | `saveLoadDeleteRoundTrip`、`duplicateFileNamesDoNotCollide`、`serviceImportsImageAndBuildsMarkdownReference`、`serviceUsesExplicitAltText`、`serviceRejectsEmptyBytes`、`serviceReportsSaveFailure`、`serviceReportsUnsupportedPlatform` | `ImageStore` 契约（保存-读回-删除）、重名不覆盖、服务层导入 / 自定义 alt / 空内容 / 写入失败 / 平台不支持 |
| `DesktopImageStoreTest`（desktopTest） | `savesFileUnderBaseDirectoryAndLoadsItBack`、`newInstanceReadsPreviouslySavedImage`、`duplicateNamesGetDistinctIds`、`rejectsPathTraversalIds`、`rejectsEmptyImage`、`deleteRemovesFile`、`defaultDirectoryIsUnderPlumeHome` | 真实临时目录落盘、换实例读回（模拟重启）、重名去重、路径穿越拒绝、空文件拒绝、删除、默认目录 |
| `MarkdownDesktopFlowTest`（desktopTest） | `markdownNoteWithImageSurvivesRestartAndRenders` | 真实 SQLDelight 文件库 + 真实 `DesktopImageStore` 的完整链路：新建笔记 → 插入 png → 正文写引用 → 换容器/Store 实例模拟重启后按 `image://<id>` 读回同一份字节 → 离屏渲染编辑 / 预览并断言非纯色 |

### 命令与取证

- `gradlew.bat :composeApp:desktopTest` → BUILD SUCCESSFUL，**89 个用例 / 0 failures / 0 errors**（改造前 46 + 本次新增 43）。
- `gradlew.bat :androidApp:assembleDebug` → BUILD SUCCESSFUL（Android actual 与选择器接入编译通过）。
- `cd harmony && gradlew.bat :shared:compileKotlinOhosArm64` → BUILD SUCCESSFUL（`commonMain` 在 CMP 1.9.2 / Kotlin 2.2.21 fork 下源码级兼容）。
- 截图（离屏渲染，480×820）：`docs/screenshots/desktop-markdown-editor.png`（编辑态 + 插入图片入口）、
  `docs/screenshots/desktop-markdown-preview.png`（富文本 + 表格 + 任务列表 + 本地图片）。
- **未覆盖**：桌面 / Android 的真实点击流程（本机会话的鼠标键盘注入被系统拒绝：`SendInput error 5` / `mouse_event 203`），
  因此用「真实数据层 + 同一 Compose 渲染器」离屏取证代替；系统选择器弹窗本身未在设备上验证。

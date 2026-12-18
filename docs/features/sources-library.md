# 资料库：PDF 预览与 TXT 查看 / 编辑（桌面）

> 状态：✅ 已实现（2026-12-18，`compileKotlinDesktop` 通过；桌面实测：资料库列表 / PDF 摘录 / TXT 编辑 / 英文界面）。

## 目标

让「引用的原始材料」不再只是图谱里的一个节点：在桌面端提供一处**资料库**，可以导入本地 PDF / TXT、预览 PDF 原文件、直接编辑 TXT 正文，并把改动写回 SQLDelight 的 `source_document`（供引用与搜索使用）。

## 用户可见行为

- 侧栏底部「资料库」（英文 Sources）打开整屏资料库页（`Ctrl+3`、菜单「知识 → 资料库」同源），左上角返回箭头回到三栏工作区。
- 左侧资料列表：每份资料显示文件名、页数（PDF）或「纯文本」、标签；顶部显示「PDF 预览 · TXT 查看与编辑 · N 份」。
- 右上角「导入文件」：本地文件选择器只收 `.pdf` / `.txt`；PDF 通过 PDFBox 抽文本并按页计数，TXT 以 UTF-8 读入。导入成功后写入仓储并自动选中。
- PDF：
  - 顶部标题 + 元信息（PDF · N 页 · 标签），下方「原文件预览」卡：上一页 /「第 i / N 页」/ 下一页，逐页渲染（宽 1000px 左右），失败给出可读提示。
  - 若该资料未关联本地原文件（如种子数据）：显示提示与「选择本地 PDF」按钮，选择后按原文件渲染；已关联的显示「重新关联 PDF」与「· 已关联原文件」。
  - 下方「文字摘录」卡显示抽取出的全文，用于引用与搜索（扫描件给出「未抽取到文字」提示）。
- TXT：「纯文本文件 · 保存后同步到资料库与引用搜索」+ 全屏高度编辑框；右上角「保存」写回仓储（`updatedAt = nowMillis()`），状态栏显示「N 字符 · 已保存 / 有未保存的修改 / 尚未保存」；空文件显示占位提示。
- 所有文案中英双语（见 [i18n-language.md](i18n-language.md)）。

## 代码设计

| 文件 | 内容 |
| --- | --- |
| `composeApp/src/commonMain/kotlin/com/asd/plume/ui/source/SourceFileService.kt` | `ImportedSource(filename, fileType, pageCount, content, pdfPath?)`；`interface SourceFileService { val supportsPdfPreview; fun pickFile(kinds): String?; fun linkedPdf(sourceId): String?; fun linkPdf(sourceId, path); fun pdfPageCount(path): Int; fun renderPdfPage(path, pageIndex, widthPx): ByteArray?; fun extractPdfText(path): String; fun readTextFile(path): String?; fun importFile(path): ImportedSource? }`；`LocalSourceFileService = staticCompositionLocalOf<SourceFileService?> { null }` |
| `composeApp/src/desktopMain/kotlin/com/asd/plume/platform/DesktopSourceFiles.kt` | JVM 实现：PDFBox 读取页数 / 文本、`PDFRenderer.renderImageWithDPI` → PNG 字节；`java.awt.FileDialog` 选文件；TXT 读写（UTF-8）；关联路径按 `sourceId` 存在桌面偏好（preferences）里 |
| `composeApp/src/commonMain/kotlin/com/asd/plume/ui/desktop/DesktopSourcesScreen.kt`（新） | `internal fun DesktopSourcesScreen(repository, onBack)`：左侧 320dp 列表 + 右侧详情；`SourceRow`、`SourcePdfPane`（翻页 / 关联 / 渲染状态）、`PdfPageView`、`SourceTextPane`（TXT 编辑 + 摘录） |
| `DesktopWorkspace.kt` | `DesktopTool.Sources` 工具页；侧栏 `SidebarAction(AppIconKind.Source, "资料库")`；`onOpenSources` 切换工具；菜单 / `AppCommand.OpenSources` |
| `composeApp/src/desktopMain/kotlin/com/asd/plume/main.kt` | 第 269 行 `CompositionLocalProvider(LocalSourceFileService provides sourceFiles)` 注入桌面实现；菜单「知识 → 资料库」、`Ctrl+3` 也在此注册（无提供方时退化为文本摘录浏览） |
| `WikiRepository` | 复用 `observeSources()`、`upsertSource(SourceDocument(...))` 保存导入与 TXT 编辑 |

## 数据流

```
用户点「导入文件」→ SourceFileService.pickFile(["pdf","txt"])
  → importFile(path)：PDF → PDFBox 页数 + 抽取文本；TXT → readTextFile
  → repository.upsertSource(SourceDocument(id, filename, fileType, pageCount, content, ..., updatedAt))
  → 列表 collectAsState 刷新 → 自动选中

PDF 预览：选中 PDF → 若 linkedPdf(sourceId) 为空 → 「选择本地 PDF」→ linkPdf
  → LaunchedEffect(page, path) → withContext(Dispatchers.Default) renderPdfPage(path, page, widthPx)
  → ByteArray → decodeToImageBitmap → 图片显示

TXT：BasicTextField 编辑 workingText → 点「保存」→ repository.upsertSource(copy(content = workingText, updatedAt = nowMillis()))
```

## 边界与未实现

- 仅桌面端有实现（`LocalSourceFileService` 在 Android / iOS / 鸿蒙未提供 → `null`，资料库入口仅桌面侧栏/菜单可见）。
- 导入目前限制 `.pdf` / `.txt`；PDF 原文件路径记录在桌面偏好中，不随数据库迁移；重新关联需用户再次选择。
- PDF 渲染在内存中逐页生成（默认宽约 1000px），不做缓存；超大 PDF 只看当前页。
- 抽取文本失败（扫描件）时仅显示摘录为空提示；不做 OCR。
- 资料库不提供删除资料 / 重命名 / 标签编辑（标签来自文件或种子数据）；导入的 id 由文件名 + 时间戳生成。

## 验证方式

- `./gradlew.bat :composeApp:compileKotlinDesktop` 通过；`desktopTest` 33 suites / 261 tests / 0 failures。
- 桌面实测（`PLUME_START` 预置页）：资料库页在中文与英文下均渲染；PDF 摘录与关联提示可见；导入 / 翻页 / 保存按钮齐全（截图 `.tools/g2-sources-en.png`）。
- 桌面实测（2026-12-18 23:45，真实鼠标 + 系统文件对话框）：给 `building-a-second-brain.pdf` 点「选择本地 PDF」→ 文件对话框选入一个本地两页测试 PDF → 顶部提示「已关联 preview-test.pdf」、列表行出现「已关联原文件」、正文逐页渲染第 1/2 页 → 点「下一页」显示第 2/2 页且「下一页」置灰（截图 `.tools/h4-pdf-linked.png`、`.tools/h4-pdf-page2.png`）。
- 桌面实测（同上）：`reading-list-2024.txt` 输入框末尾追加文字 →「33 字符 · 有未保存的修改」、保存按钮变主色 → 点「保存」→ 顶部「已保存 reading-list-2024.txt」、状态回到「33 字符 · 已保存」、保存按钮置灰（截图 `.tools/h4-txt-edit.png`、`.tools/h4-txt-saved.png`）。
- 实测后已用测试前备份的 `plume.db` 还原并重启应用，验证产生的关联与文本改动未留在用户数据里；重启后持久化未另行验证（按实现保存即写库）。

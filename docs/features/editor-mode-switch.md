# 编辑 / 预览切换与 Markdown 层级

## 目标

笔记编辑器要能在「Markdown 源码」与「渲染结果」之间来回切换，且切换入口在窄屏（鸿蒙手机 1280×2832@3.2x）上也必须一眼可见、一点即达；只写 `#` / `##` / `###` 的标题要渲染出真实的大小层级，而不是三段一样大的字。

## 用户可见行为

- 顶栏只保留「返回 / 删除 / 保存」。内容区顶部恒有一行**模式条**：左侧 `✦ Markdown 编辑` 或 `✦ 预览效果`，右侧是「编辑 | 预览」胶囊分段按钮，当前项落主色底。
- 点「预览」立即渲染：`#` → 一级标题、`##` → 二级、`###` → 三级，序号 / 前缀符不显示；有序列表只显示 `1.` 这种序号，不重复。
- 插入图片后自动回到「编辑」模式，光标落在插入的图片引用之后。

## 代码设计

- `composeApp/src/commonMain/kotlin/com/asd/plume/ui/note/NoteEditorScreen.kt`
  - `EditorModeBar(mode, onChange)`：模式条，独立成一行，不放进 `TopAppBar.actions`（那里在窄屏会被删除/保存挤没）。
  - `EditorModeToggle`：胶囊分段，`Surface(color = primary / Transparent)`。
  - `Scaffold` 内容区 `Column` 自己 `.padding(innerPadding)`，再分派 `EditorMode.Edit -> EditorBody` / `EditorMode.Preview -> PreviewBody`，两者收到 `PaddingValues(0.dp)`（内边距已由外层吃掉）。
- `composeApp/src/commonMain/kotlin/com/asd/plume/markdown/`：块级解析（标题 / 列表 / 引用 / 代码 / 表格 / 图片），标题按 `#` 个数映射 `headlineSmall / titleLarge / titleMedium / titleSmall / bodyLarge`。

## 数据流

`mode` 是 `remember(noteId)` 的组合状态 → 点分段按钮改值 → `when(mode)` 切换正文组合函数；正文文本始终是同一份 `TextFieldValue`，预览只读它，不产生第二份数据。

## 边界

- 预览态里不能编辑；想改内容先切回「编辑」。
- 图片在预览里由 `MarkdownImageService` 按 `image://<id>` 异步解码，平台不支持时显示占位说明。

## 验证

- 桌面端 480×820：打开任何笔记即可看到模式条（截图 `docs/screenshots/desktop-editor-modebar.png`）。
- 粘贴 `# 一级标题 / ## 二级标题 / ### 三级标题` 后切「预览」，三级标题字号依次变小（截图 `docs/screenshots/desktop-markdown-hierarchy.png`）。
- 鸿蒙真机（HarmonyOS 1264×1848）：模式条显示为「✦ Markdown 编辑 + 编辑|预览」一行，见截图 `docs/screenshots/harmony-editor-modebar.jpeg`。共享代码改动必须重新 `publishDebugBinariesToHarmonyApp` 再 `assembleHap`，否则看到的是旧 .so 里的界面。

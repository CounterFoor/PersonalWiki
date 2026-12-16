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

---

# 所见即所得编辑（Typora 式，2026-12-17）

## 目标

编辑区本身就要像 Typora：写 Markdown 时看到的是排版结果，而不是满屏语法符号；但保存的仍然是纯 Markdown。
打字过程不能被打断——回车续写列表、括号自动配对、快捷键加粗；手机上有一排格式按钮补上快捷键。

> 与上半部分的关系：「编辑 / 预览」两个模式保留不动，只是「编辑」模式里的正文从「原样源码」升级为「所见即所得」。

## 用户可见行为

| 场景 | 行为 |
| --- | --- |
| 标题 | 输入 `## 小标题` 回车后，这一行直接显示为二级标题字号；`## ` 只在**光标回到这一行时**淡灰显示，移开即隐藏 |
| 粗体 / 斜体 / 行内代码 | `**粗**` 显示为粗体、`*斜*` 为斜体、`` `码` `` 为等宽带底色；两侧符号在非光标行隐藏 |
| 链接 | `[文档](a.md)` 显示为带下划线的「文档」，URL 隐藏；光标进入该行时恢复完整源码 |
| 列表 / 待办 | `- 一`、`- [ ] 待办`、`1. 一` 的符号始终淡色可见（隐藏会让人以为缩进丢了） |
| 引用 | `> ` 始终可见，正文斜体 |
| 代码块 | ``` 围栏与内容保持等宽、语法符号原样显示，块内不做行内解析 |
| 图片引用 | `![图](image://id)` 原样显示为淡色等宽（编辑框画不了图片，隐藏会让整行像消失） |
| 回车续写 | 列表项末尾回车 → 自动出现同级下一个符号（有序 +1、待办重置为 `[ ]`）；**空**列表项回车 → 结束列表、光标落到下方空行；引用同理 |
| 括号配对 | 输入 `(` `[` `{` `` ` `` 自动补闭合符、光标停中间；紧接着输入同一闭合符 → 光标直接越过，不会变成 `))` |
| 反引号 | 前一个字符已是 `` ` `` 时不配对，因此敲三个反引号恰好得到代码围栏 |
| 快捷键（桌面） | `Ctrl+B` 粗体、`Ctrl+I` 斜体、`Ctrl+E` 行内代码、`Ctrl+K` 链接、`Alt+1/2/3` 一~三级标题 |
| 格式栏（手机） | 正文上方一排：B / I / </> / 链接 / H1 H2 H3 / • / 1. / ☑ / ❝ |
| 保存 | 保存的永远是原始 Markdown，数据库与导出格式不变 |

## 代码设计

| 文件 | 职责 |
| --- | --- |
| `markdown/MarkdownLive.kt`（新） | 纯函数 `liveRuns(text, selStart, selEnd)`：逐行算出「哪一段是什么样式」（`LiveKind` + `LiveRun` 区间）。核心规则：选区触及的行 → 语法符号 `MarkerVisible`（淡色），其余行 → `MarkerHidden`。围栏块内整行 `CodeBlock`；`_` 夹在字母之间不算斜体。复用渲染器同一条 `INLINE_PATTERN` |
| `markdown/MarkdownTyping.kt`（新） | 纯逻辑。`afterChange(old, new, cursor, composing)`：文本只多一个字符且光标紧随时才干预（输入法组词中一律不动）。`toggleWrap` / `setHeading` / `toggleLinePrefix` / `insertLink` 为格式操作，`MarkdownFormat` 枚举统一分发 |
| `ui/note/MarkdownLiveField.kt`（新） | `VisualTransformation` 把 `LiveRun` 翻成 `SpanStyle`。**隐藏 = 透明 + 1sp 而不是删字符**，因此 `OffsetMapping.Identity` 恒成立，光标 / 选区 / 输入法都不需特殊处理。整篇无文字样式时用 `VisualTransformation.None`（长文连续打字不掉帧）。`MarkdownFormatBar` 是手机格式栏，`onPreviewKeyEvent` 接桌面快捷键 |
| `ui/note/NoteEditorScreen.kt` | 正文输入框换成 `MarkdownLiveField` + `MarkdownFormatBar`，占位文案改成 Markdown 用法提示 |
| `ui/desktop/DesktopNoteEditor.kt` | 正文换成 `MarkdownLiveField`（带 `onFormat`），最小高度 420dp、正文 16sp / 行高 30sp |

## 数据流

无新增业务状态：`TextFieldValue` 仍是唯一正文状态，保存、撤销、草稿导入、插入图片完全不变。
样式是**派生数据**——每次（文本, 选区）变化用 `remember` 重算一次 `LivePlan`，不写回任何地方。

## 边界

- **表格**仍按原始文本显示：等宽对齐在编辑中改一个字就会跳，暂不做。
- **隐藏符号处点击**：`VisualTransformation` 没有点击映射，点在隐藏区域不会把光标放进去（CMP 限制）；点可见文字与方向键移动正常。
- **标题整行样式**靠「与行内样式区间重叠、后写入者覆盖同名字段」实现（字号取标题、字重取粗体）。
- **有序列表序号**续写只按「上一项 +1」，不重排整段编号。
- 嵌套 `***粗斜***` 不在支持范围内。
- **已编译验证（2026-12-17）**：桌面 `desktopTest` 33 suites / 261 tests 全绿，打包 exe 实机走查通过；Android / 鸿蒙端本轮未重编。

## 验证（所见即所得编辑）

```bash
./gradlew.bat :composeApp:desktopTest :androidApp:assembleDebug
cd harmony && ./gradlew.bat :shared:compileKotlinOhosArm64
```

新增单测（纯函数，无需 Compose）：

- `commonTest/.../markdown/MarkdownTypingTest.kt`：回车续列表 / 待办 / 引用、空项结束列表、代码块内不干预、括号配对与跳过、反引号不配对、光标不在新字符后不干预、粗体包裹与取消、斜体不吞粗体标记、标题切换级别、四种行前缀增删、链接插入。
- `commonTest/.../markdown/MarkdownLiveTest.kt`：非活动行隐藏 `# `、活动行显示、光标在行尾归属该行、粗体 / 链接 / 图片 / 引用 / 列表 / 代码块的样式与隐藏范围、`_` 标识符不斜体、纯文本走快路径、区间不越界。

实机走查：

1. 桌面：输入 `## 起标题` 回车 → 立刻标题大字；↑ 回到该行 → `## ` 淡色出现。
2. 输入 `- 一` 回车 → 自动 `- `；再回车（空项）→ 列表结束、光标在下方空行。
3. 输入 `**粗**` 后移到下一行 → 星号消失、文字加粗；保存后切「预览」与原文一致。
4. 手机：格式栏点 B 包裹选区；点 ☑ 把三行变成待办。
5. 中文输入法组词过程中不应出现任何自动改写。

### 复验记录（2026-12-17 · 桌面）

- `./gradlew.bat :composeApp:desktopTest`：**33 suites / 261 tests / 0 failures**（首跑 6 个失败已修，见下）；`createDistributable -x downloadWix` 成功。
- 打包 exe 实机走查：新建空笔记 → 粘贴含标题 / 粗体 / 斜体 / 行内代码 / 链接 / 列表 / 引用 / 有序列表的 Markdown，标题字号、粗斜体、代码底色、链接下划线、列表序号即时生效；关闭未保存草稿后列表篇数不变。
- 首跑修复：
  - `MarkdownTyping.afterChange` 删掉「光标必须在文本末尾」的过严守卫——行内补括号 / 跳过闭合符时光标并不在末尾。
  - `toggleWrap` 加「选区本身处在更长标记内」守卫，避免给 `**粗体**` 加斜体时误拆外层标记。
  - 三条用例笔误（光标位置、标题 run 末尾下标、链接后的光标位置）；`onlyPlainAndMarkerRunsStillCountAsPlain` 按文档「列表符号始终淡色」改为 `# ` 才算 plain、`- ` 不算。
- 同轮修复桌面「新建」缺陷：此前点「新建」只开出「新笔记」页签却显示空状态（`DesktopNotesDetail` 没覆盖 `selectedNoteId=null / draft=null / activeTab=Draft` 的空白草稿）；现直接进入空白编辑器（`creatingDraft` 分支）。
- Android / 鸿蒙端本轮未重编。

## 验证（模式条与标题层级）

- 桌面端 480×820：打开任何笔记即可看到模式条（截图 `docs/screenshots/desktop-editor-modebar.png`）。
- 粘贴 `# 一级标题 / ## 二级标题 / ### 三级标题` 后切「预览」，三级标题字号依次变小（截图 `docs/screenshots/desktop-markdown-hierarchy.png`）。
- 鸿蒙真机（HarmonyOS 1264×1848）：模式条显示为「✦ Markdown 编辑 + 编辑|预览」一行，见截图 `docs/screenshots/harmony-editor-modebar.jpeg`。共享代码改动必须重新 `publishDebugBinariesToHarmonyApp` 再 `assembleHap`，否则看到的是旧 .so 里的界面。

# 特性设计：笔记

## 目标

覆盖"看得到、找得到、改得了、删得掉"四个最小操作，作为知识管理能力的底座；标签与双链在后续特性里扩展，不改本页接口形状。

## 用户可见行为

- **列表**：按更新时间倒序；卡片显示标题、内容摘要（最多两行）、标签、相对时间（刚刚 / N 分钟前 / N 小时前 / N 天前 / N 个月前）、删除入口。
- **搜索**：顶部输入框，输入即过滤，命中标题或内容或任一标签（大小写不敏感）。
- **空态**：无笔记时提示"还没有笔记，点右下角 + 新建一条"；搜索无结果时提示"没有匹配「关键词」的笔记"。
- **新建 / 编辑**：标题必填（为空时保存禁用），内容多行；编辑态额外提供删除。
- **首页头部**：渐变头图标题「羽记」，副标题固定为「知识，连接成网。」，其下是三枚统计徽章（条笔记 / 个标签 / 有标签）。
- **列表底部留白**：最后一张卡片下方只有一个 `Spacing.md`（12dp）小间距，直接贴在底部导航栏上方；
  不再保留早期给浮动新建按钮预留的 `Spacing.listBottom`（112dp）整块空白。
- **Markdown 编辑 / 预览**：编辑页顶部可切换「编辑 / 预览」，预览把 Markdown 渲染成富文本；支持「插入图片」（桌面 / Android），图片复制到应用数据目录并以 `![alt](image://id)` 引用。详见 [markdown-editor.md](markdown-editor.md)。
- **示例数据**：首次启动放 3 条示例，避免空屏。

## 代码设计

| 文件 | 职责 |
| --- | --- |
| `.../domain/Note.kt` | 领域模型 `Note(id, title, content, updatedAt: Long, tags: List<String>)` |
| `.../domain/NoteRepository.kt` | `observeNotes(): Flow<List<Note>>` / `suspend get/upsert/delete` |
| `.../ui/notes/NotesListScreen.kt` | 列表 + 搜索 + FAB + 空态；私有 `NoteCard` |
| `.../ui/note/NoteEditorScreen.kt` | 新建/编辑共用页，`LaunchedEffect(noteId)` 回填；编辑 / 预览切换与插入图片入口 |
| `.../markdown/MarkdownModel.kt` | Markdown 解析：`MdBlock` / `MdInline`、`parseBlocks` / `parseInline` |
| `.../image/ImageStore.kt` | 图片仓库契约与 expect `rememberImageStore` / `rememberImagePicker` |
| `.../util/TimeFormat.kt` | `relativeTimeLabel(now: Long, timestamp: Long): String` |
| `.../data/InMemoryNoteRepository.kt` | 内存实现 + `SampleNotes`（时间基准 `1_760_000_000_000L`） |

```kotlin
@Composable
fun NotesListScreen(
    repository: NoteRepository,
    onCreateNote: () -> Unit,
    onOpenNote: (String) -> Unit,
    onSelectTab: (Screen) -> Unit
)

@Composable
fun NoteEditorScreen(repository: NoteRepository, noteId: String?, onDone: () -> Unit)
```

- **过滤在 UI 层用 `remember(notes, query)` 计算**：数据量小（个人笔记）不必下推到 SQL；等接全文搜索（FTS）时把 `query` 传给仓库，接口不变、只换实现。
- **相对时间用 `nowMillis()`（expect）而非 `System.currentTimeMillis`**：跨平台统一入口，测试里可直接传固定 `now`。
- **删除放在卡片上**：个人工具误删成本低、无回收站；后续加撤销 Snackbar 时只改 `NoteCard`。
- **编辑页不自动保存**：显式"保存"更符合笔记场景的预期，避免半成品脏数据。

### 首页文案与底部留白

需求 ② 的两处改动都在 `composeApp/src/commonMain/kotlin/com/asd/plume/ui/notes/NotesListScreen.kt`：

| 位置 | 改造前 | 现在 | 原因 |
| --- | --- | --- | --- |
| `HeroHeader(subtitle = ...)`（`NotesListScreen.kt:113`） | 「笔记与百科放在一处：记录、引用、再连成网。」 | 「知识，连接成网。」 | 一行说清产品定位；短句在 480dp 窄屏不会折行，头图高度稳定 |
| `LazyColumn.contentPadding.bottom`（`NotesListScreen.kt:106`） | `Spacing.listBottom`（112dp） | `Spacing.md`（12dp） | 底部导航栏的占位已由 `Scaffold` 的 `innerPadding` 给出（`bottomBar` 会撑出高度）；112dp 是早期为浮动按钮预留的整块空白，视觉上是一段没有内容的死区 |

- **`Spacing.listBottom`（112dp）不要再当列表底部内边距**：它保留给「需要给悬浮元素整块让位」的页面；
  笔记列表的取舍是「零死区」，只留 12dp 呼吸位。
- 间距令牌定义在 `composeApp/src/commonMain/kotlin/com/asd/plume/ui/theme/Dimens.kt`（`Spacing.md = 12.dp`、`Spacing.listBottom = 112.dp`）。
- 截图：`docs/screenshots/notes-home-bottom.png`（新的副标题 + 最后一张卡片直接贴住底部导航栏）。

## 数据流

```
NoteRepository.observeNotes() ──collectAsState──▶ NotesListScreen
        ▲                                             │
        │ upsert / delete                             │ 点击卡片 / 新建
   NoteEditorScreen ◀── onOpenNote(id) / onCreateNote ─┘
```

## 边界与未实现

- 标签暂只展示与搜索，编辑页的标签输入框在后续版本补充交互细节。
- Markdown 渲染 / 预览 / 插入图片见 [markdown-editor.md](markdown-editor.md)；暂无富文本工具栏、图片缩放与管理（孤儿图片清理待后续）。
- **首页底部留白的取舍**：去掉 112dp 之后，`floatingActionButton` 仍浮在右下角（`NotesListScreen.kt:94`），
  滚到列表末尾时最后一张卡片的右下角会被 FAB 压住一小块（见截图）。当前接受这个重叠，
  若后续要两者兼得，只给列表加「FAB 高度的一半」作为安全区即可，不要退回整块空白。
- 无分页（一次性加载全部笔记）。

## 验证方式

- 单测：`InMemoryNoteRepositoryTest`（增删改查 + 排序）、`TimeFormatTest`（各时间档位边界）、`SqlDelightNoteRepositoryTest`（持久化实现同行为）、`MarkdownParserTest`（Markdown 块级/行内解析）、`MarkdownEditingTest`（插入片段光标计算）。
- 手工：Android 模拟器（新建 "KMP Smoke Test" 保存后置顶显示"刚刚"）、鸿蒙模拟器（标题 `H` 保存成功）、桌面窗口截图。
- 首页改动：桌面 480×820 离屏渲染截图 `docs/screenshots/notes-home-bottom.png`（副标题文案 + 末尾卡片与导航栏的间距）；
  `:composeApp:desktopTest` 全绿、`:androidApp:assembleDebug` 成功（文案与间距改动不影响数据层用例）。

# 特性设计：笔记

## 目标

覆盖"看得到、找得到、改得了、删得掉"四个最小操作，作为知识管理能力的底座；标签与双链在后续特性里扩展，不改本页接口形状。

## 用户可见行为

- **列表**：按更新时间倒序；卡片显示标题、内容摘要（最多两行）、标签、相对时间（刚刚 / N 分钟前 / N 小时前 / N 天前 / N 个月前）、删除入口。
- **搜索**：顶部输入框，输入即过滤，命中标题或内容或任一标签（大小写不敏感）。
- **空态**：无笔记时提示"还没有笔记，点右下角 + 新建一条"；搜索无结果时提示"没有匹配「关键词」的笔记"。
- **新建 / 编辑**：标题必填（为空时保存禁用），内容多行；编辑态额外提供删除。
- **示例数据**：首次启动放 3 条示例，避免空屏。

## 代码设计

| 文件 | 职责 |
| --- | --- |
| `.../domain/Note.kt` | 领域模型 `Note(id, title, content, updatedAt: Long, tags: List<String>)` |
| `.../domain/NoteRepository.kt` | `observeNotes(): Flow<List<Note>>` / `suspend get/upsert/delete` |
| `.../ui/notes/NotesListScreen.kt` | 列表 + 搜索 + FAB + 空态；私有 `NoteCard` |
| `.../ui/note/NoteEditorScreen.kt` | 新建/编辑共用页，`LaunchedEffect(noteId)` 回填 |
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

## 数据流

```
NoteRepository.observeNotes() ──collectAsState──▶ NotesListScreen
        ▲                                             │
        │ upsert / delete                             │ 点击卡片 / 新建
   NoteEditorScreen ◀── onOpenNote(id) / onCreateNote ─┘
```

## 边界与未实现

- 标签暂只展示与搜索，无编辑入口（编辑页未暴露标签输入）。
- 无 Markdown 渲染、无富文本、无图片附件。
- 无分页（一次性加载全部笔记）。

## 验证方式

- 单测：`InMemoryNoteRepositoryTest`（增删改查 + 排序）、`TimeFormatTest`（各时间档位边界）、`SqlDelightNoteRepositoryTest`（持久化实现同行为）。
- 手工：Android 模拟器（新建 "KMP Smoke Test" 保存后置顶显示"刚刚"）、鸿蒙模拟器（标题 `H` 保存成功）、桌面窗口截图。

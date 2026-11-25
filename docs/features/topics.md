# 话题（Topic）体系

> 需求来源：用户反馈第 8 条——「支持百科根据话题进行区分，并在笔记里可以设置为已有的话题，并且支持创建话题」。

## 目标

- 用一层轻量的「话题」把笔记与百科页归拢成主题簇，而不是只靠标签。
- 话题是**本地元数据**，不写进 markdown 正文，也不改变已有页面的引用语义（引用图仍由脚注与跨页链接决定）。
- 允许用户在笔记里选已有话题、在笔记里新建话题、在百科页给页面改归属。

## 用户可见行为

| 位置 | 行为 |
| --- | --- |
| 笔记列表 | 搜索框下方出现话题筛选行：`全部` + 各话题；点击即过滤；卡片上话题胶囊排在标签之前 |
| 笔记编辑 | 标题下方一行话题胶囊：`未分类` / 各话题 / `+ 新建话题`；点 `+ 新建话题` 弹对话框输入名字，创建后自动选中 |
| 百科列表 | 按话题分组（`实践`、`方法`…），没有话题的页面归到 `未分类`；总览页始终作为枢纽卡单独展示 |
| 百科详情 | 标签行下方同样有话题胶囊，点击即写入该页归属，再点一次取消回「未分类」 |

## 代码设计

### 领域层

| 文件 | 内容 |
| --- | --- |
| `composeApp/src/commonMain/kotlin/com/personalwiki/domain/Topic.kt` | `data class Topic(id, name, createdAt)`；`interface TopicRepository { observeTopics(); ensure(name); rename(id,name); delete(id) }` |
| `domain/Note.kt` | 新增 `val topicId: String? = null`（`null` = 未分类） |
| `wiki/WikiModels.kt` | `WikiPage` 新增 `val topicId: String? = null` |

`ensure(name)` 的语义是「按名字取或创建」：忽略大小写去重，返回已有或新建的 `Topic`，这样 UI 不需要先查再插。

### 存储层

| 文件 | 说明 |
| --- | --- |
| `sqliteMain/sqldelight/com/personalwiki/db/Topic.sq` | `topic(id TEXT PK, name TEXT NOT NULL, created_at INTEGER NOT NULL)` + 唯一索引 `topic_name`；查询 `selectAll` / `selectByName` / `countAll` / `insertOrReplace` / `deleteById` |
| `sqliteMain/sqldelight/.../Note.sq` | 新增 `topic_id TEXT` 列，`insertOrReplace` 带该列 |
| `sqliteMain/sqldelight/.../Wiki.sq` | `wiki_page` 新增 `topic_id TEXT`，新增 `updatePageTopic: UPDATE wiki_page SET topic_id = ? WHERE path = ?` |
| `sqliteMain/.../data/SqlDelightTopicRepository.kt` | `SqlDelightTopicRepository(driver)`，`init { seedIfEmpty(); topics.value = readAll() }`，写操作走 `Dispatchers.Default` |
| `sqliteMain/.../data/SchemaUpgrade.kt` | 老库升级：`CREATE TABLE IF NOT EXISTS topic(...)` + 用 `PRAGMA table_info` 判断后 `ALTER TABLE note/wiki_page ADD COLUMN topic_id TEXT`。**`Schema.create` 只在首启执行，旧库不会自动补列**，所以三端容器都要调 `SchemaUpgrade.ensure(driver)` |
| `harmony/shared/src/ohosMain/.../data/OhosRepositories.kt` | 鸿蒙侧 `FileTopicRepository` 读写 `topics.rec`（见 `harmony-persistence.md`） |

### UI 层

| 文件 | 说明 |
| --- | --- |
| `ui/components/Common.kt` | `TopicChip(text, selected, onClick, modifier, leading)`（选中态切 `primary`，未选中 `surfaceContainerHigh`，圆角 50）；`ChipRow { }`（`LazyRow` + `spacedBy(8.dp)`，供各屏复用） |
| `ui/notes/NotesListScreen.kt` | 收集 `topics`，`selectedTopicId` 用 `rememberSaveable` 记住；过滤条件 `topicOk && queryOk`；`NoteCard` 显示话题胶囊 |
| `ui/note/NoteEditorScreen.kt` | 话题行 + `AlertDialog` 新建话题（`topicRepository.ensure(name)` 后选中返回的 id） |
| `ui/wiki/WikiListScreen.kt` | `buildList { topics.forEach { … }; 未归属 → "未分类" }` 生成分组 |
| `ui/wiki/WikiPageScreen.kt` | 话题胶囊调用 `repository.setPageTopic(path, topicId)` |
| `ui/wiki/WikiRepository.kt` | 接口新增 `suspend fun setPageTopic(path: String, topicId: String?)` |

## 数据流

```
用户点话题胶囊
      │
      ▼
NoteEditorScreen / WikiPageScreen
      │  topicRepository.ensure(name)  ── 新建
      │  repository.setPageTopic(path, id)
      ▼
SqlDelightTopicRepository / SqlDelightWikiRepository
      │  topic 表 / wiki_page.topic_id
      ▼
StateFlow<List<Topic>> / StateFlow<List<WikiPage>>
      ▼
列表按话题分组、卡片显示话题胶囊
```

## 边界与未实现

- 话题暂不支持重命名/删除的 UI（仓储层已有 `rename`/`delete`，接口留好）。
- 删除话题不会清空引用了它的话题 id；当前实现会表现为「未分类」，因为分组时找不到匹配的 `Topic`。
- 话题不参与引用图，也不影响 lint / 搜索排序。

## 验证方式

- `:composeApp:desktopTest`：`SqlDelightWikiRepositoryTest` 覆盖页面写入与删除后的边变化；话题列经 `SchemaUpgrade` 在旧库上补齐。
- 桌面实跑：新建话题 → 笔记归属 → 列表分组切换。
- 鸿蒙实跑（模拟器）：笔记列表出现 `全部/实践/方法/阅读`，编辑页可切话题，重启应用后归属仍在（写入 `topics.rec` / `notes.rec`）。

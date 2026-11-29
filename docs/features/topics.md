# 知识网络（Topic）与文档标签（Tag）

> 需求来源：用户反馈第 8 条与后续规格纠正——「我之前所述的 topic，是指一个知识网络对应一个 topic，一份文档应该对应多个 tag，你应该将文档对应的 tag 理解成 topic，这是规格错误需要修改」。

## 目标

- **Topic = 知识网络**：一个独立的图谱空间，用来隔离互不相干的知识域（例如「学习方法论」「产品设计」）。
- **Tag = 文档标签**：一份文档（百科页或笔记）可以挂多个标签，标签是检索与聚合的主手段。
- 两者分工明确：网络决定「在哪个图里」，标签决定「是什么内容」。

## 用户可见行为

| 位置 | 行为 |
| --- | --- |
| 笔记列表 | 搜索框下方是**标签**筛选行（`全部` + `#标签`）；卡片最多显示 3 个标签胶囊 |
| 笔记编辑 | 正文上方一行标签输入（Tag 图标 + 文本框），逗号分隔多个标签，保存时去重去 `#` |
| 百科列表 | 两行筛选：第一行是**最近使用**的 3 个知识网络 + 「全部网络」入口（点击打开全量选择抽屉：搜索框、按名称排序的完整网络列表、当前选中态、`未归属`、`+ 新建网络`），第二行**标签**（`全部标签` + `#标签`）；按「网络 ∩ 标签」过滤后按更新时间倒序；卡片显示日期、路径与最多 3 个标签 |
| 百科详情 | 标签行下方是知识网络选择行（`未归属` + 各网络），点击写入归属，再点一次取消 |
| 知识网络页 | 顶栏「3D」按钮进入沉浸式立方体视图（见 `wiki-orbit-3d.md`） |

## 代码设计

### 领域层

| 文件 | 内容 |
| --- | --- |
| `composeApp/src/commonMain/kotlin/com/asd/plume/domain/Topic.kt` | `data class Topic(id, name, description: String = "", createdAt: Long = 0L, lastUsedAt: Long = 0L)`；`interface TopicRepository { observeTopics(); suspend fun ensure(name, description = ""): Topic; suspend fun rename(id, name); suspend fun delete(id); suspend fun markUsed(id) }`——`lastUsedAt` 供「最近使用」排序，`markUsed` 在选中网络 / 新建网络 / 进入 3D / 详情页归属时写入 |
| `domain/Note.kt` | `data class Note(id, title, content, updatedAt, tags: List<String>)`——**没有 topicId**，笔记只靠标签归类 |
| `wiki/WikiModels.kt` | `WikiPage` 保留 `topicId: String?`（所属知识网络，`null` = 未归属）与 `tags: List<String>`（frontmatter 的 `tags`） |

`ensure(name, description)` 是「按名字取或创建」：`name.trim()` 后按唯一索引 `topic_name` 精确匹配（大小写敏感），
命中则返回已有网络，否则以 `topic-<nowMillis>` 为 id 新建；空名直接 `require` 失败。筛选交互的完整设计见
[wiki-network-picker.md](wiki-network-picker.md)。

### 存储层

| 文件 | 说明 |
| --- | --- |
| `sqliteMain/sqldelight/com/asd/plume/db/Topic.sq` | `topic(id TEXT PK, name TEXT NOT NULL, description TEXT NOT NULL DEFAULT '', created_at INTEGER NOT NULL, last_used_at INTEGER NOT NULL DEFAULT 0)` + 唯一索引 `topic_name`；`markUsed` 更新最近打开时间 |
| `sqliteMain/sqldelight/.../Wiki.sq` | `wiki_page.topic_id` 继续承载「所属知识网络」；`updatePageTopic` 写入归属 |
| `sqliteMain/sqldelight/.../Note.sq` | 保留历史 `topic_id` 列但**不再使用**（写入 `null`），避免老库迁移破坏 |
| `sqliteMain/.../data/SqlDelightTopicRepository.kt` | 读写 `description` 与 `last_used_at`；`init { seedIfEmpty(); topics.value = readAll() }`；`markUsed` 落库后重查全表刷新 flow |
| `sqliteMain/.../data/SchemaUpgrade.kt` | 幂等补表补列：`topic.description`、`topic.last_used_at` 经 `PRAGMA table_info` 判断后 `ALTER TABLE`；`note.topic_id` / `wiki_page.topic_id` 保持兼容 |
| `harmony/shared/src/ohosMain/.../data/OhosRepositories.kt` | 鸿蒙记录文件同步 5 列 topic（新增 `lastUsedAt`）；读取兼容旧 3/4 列（缺列时 `lastUsedAt = 0L`） |

### 表现层

| 文件 | 变化 |
| --- | --- |
| `ui/notes/NotesListScreen.kt` | 标签筛选（`selectedTag`），卡片展示标签；不再接收 `topicRepository` |
| `ui/note/NoteEditorScreen.kt` | 标签输入行 + `parseTags(raw)`（中英文逗号切分、去 `#`、去空、去重） |
| `ui/wiki/WikiListScreen.kt` | 第一行「最近使用」3 个网络 + 「全部网络」入口（`NetworkPickerSheet` 抽屉：搜索 / 全量按名排序 / 选中态 / 未归属 / 新建）；第二行标签 chips；`+ 新建网络` 对话框；`PageCard` 展示标签；`onOpenOrbit` 进入 3D |
| `ui/wiki/WikiPageScreen.kt` | 「知识网络」选择行 |
| `ui/wiki/WikiOrbitScreen.kt` | 3D 沉浸式视图（见 `wiki-orbit-3d.md`） |

## 数据流

```
WikiPage.topicId ─┐
                  ├─→ 百科列表：网络筛选 → 标签筛选 → 按 updatedAt 倒序
WikiPage.tags  ───┘

Note.tags ────────→ 笔记列表：标签筛选项 = 所有笔记 tags 的并集去重

TopicRepository.observeTopics() ─→ 网络 chips / 新建网络 / 详情页归属 / 3D 标题

Topic.lastUsedAt + WikiPage.updatedAt ─→ 最近使用前 3 个网络（其余经「全部网络」抽屉选择）
```

## 边界与未实现

- 标签没有独立管理页（重命名/合并需逐篇改），也没有标签颜色。
- 页面可在详情页随时换网络或回到「未归属」；网络本身没有独立开关。
- 笔记与百科页的标签**尚未互相引用**（同名 `#方法` 不构成跨类型关系）。
- 鸿蒙端记录文件是「全量覆盖写」，网络/标签数量上千时需要换成增量写。

## 验证方式

| 项 | 方式 |
| --- | --- |
| 语义正确性 | `:composeApp:desktopTest` 全绿（仓储、检索、lint、graph 均按「网络 + 标签」模型工作；含 Markdown 新增用例后共 89 例） |
| 三端编译 | `:androidApp:assembleDebug`、`harmony/:shared:compileKotlinOhosArm64` |
| 交互 | 桌面 `PLUME_START=wiki` 与 `PLUME_START=orbit` 截图 |
| 迁移 | 老库（缺 `topic.description`）启动后自动补列，数据不丢 |

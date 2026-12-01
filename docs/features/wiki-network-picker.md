# 特性设计：知识网络筛选（最近使用 + 全量选择器）

## 目标

知识网络（`Topic`）是「一个图谱空间」，数量会随使用不断增长。改造前百科列表把**全部网络**平铺成一行横向 `chips`，
网络一多就只能横向滑动硬找，既看不见全貌也没有搜索。本次把「筛选入口」拆成两层：

1. **第一行只放最近使用的 3 个网络 + 一个全量入口**，常用网络一键可达，行宽恒定；
2. **全量入口打开底部抽屉**：搜索、按名称排序的完整列表、当前选中态、文档计数、「未归属」与「新建网络」。

「最近使用」不是假排序，而是有真实记录：`Topic.lastUsedAt` 由用户动作写入并**持久化到数据库**，
排序键取 `max(lastUsedAt, 该网络下页面最近更新时间)`，因此全新安装、或从旧版本升级上来的用户也有合理的初始顺序。

## 用户可见行为

- **第一行（`NetworkFilterRow`）**：最多 3 个最近使用的网络 chip + 1 个全量入口 chip。
  - 点已选中的最近 chip → 取消选择，回到「全部网络」；点未选中的 → 选中该网络。
  - 全量入口的文案有三态：默认「全部网络」；选中「未归属」时显示「未归属」；
    选中的网络**不在最近 3 个里**时直接显示该网络名（入口同时高亮，用户始终知道自己筛的是哪个网络）。
- **底部抽屉（`NetworkPickerSheet`）**：
  - 标题「选择知识网络」+ 右侧「N 个网络」；顶部搜索框「搜索网络名称或描述」（大小写不敏感，命中 `name` 或 `description`）。
  - 列表固定按**名称升序**排列（不按最近使用，避免每次打开顺序跳动）；每项右侧标注「N 篇文档」，有描述时追加「· 描述」。
  - 选中项用 `RadioButton` + `secondaryContainer` 底色标出；选择后抽屉关闭。
  - 固定两项：**全部网络**（副标题「共 N 篇文档」）、**未归属**（副标题「还没归到网络的 N 篇文档」）。
  - 空态两种文案：没有任何网络 →「还没有知识网络，点下面新建一个」；搜索无命中 →「没有匹配的网络」。
  - 底部「新建网络」入口（`+` 图标）→ 打开新建对话框；创建成功后自动选中新网络并刷新最近使用。
- **筛选语义与改造前一致**：切换网络会清空标签筛选；切换标签保留当前网络（「网络 ∩ 标签」两级筛选）。
  内容区标题随选择变化：`未归属文档` / 网络名 / `全部文档`，已选标签时追加 ` · #tag`。
- **「未归属」是 UI 哨兵，不是网络**：它只表示「`topicId == null` 的文档」，
  因此进 3D 视图时按「全部网络」打开（`topicForOrbit = null`），不会把哨兵当成网络 id 传下去。
- **「最近使用」在哪些动作上记录**：
  - 在第一行或抽屉里选中某个网络（`selectNetwork`）；
  - 新建网络（创建后 `markUsed`，新网络立刻出现在第一行）；
  - 从百科列表进入该网络的 3D 视图；
  - 在百科详情页把某个页面归属到该网络（「最近归属」也算最近使用）。
- **截图**：
  - `docs/screenshots/wiki-networks-recents.png`：第一行只剩最近 3 个 + 全量入口；
  - `docs/screenshots/wiki-network-picker.png`：抽屉（搜索 / 全量列表 / 选中态 / 未归属 / 新建）；
  - `docs/screenshots/wiki-network-chips.png`：入口 chip 的三种文案态。

## 代码设计

| 文件 | 职责 |
| --- | --- |
| `composeApp/src/commonMain/kotlin/com/asd/plume/domain/Topic.kt` | `Topic` 新增 `lastUsedAt`；`TopicRepository` 新增 `markUsed(id)` |
| `composeApp/src/commonMain/kotlin/com/asd/plume/data/InMemoryTopicRepository.kt` | 内存实现：`markUsed` 用 `nowMillis()` 更新 `lastUsedAt`（供预览与无持久化场景） |
| `composeApp/src/sqliteMain/kotlin/com/asd/plume/data/SqlDelightTopicRepository.kt` | SQLDelight 实现：`markUsed` 落库、`toDomain` 映射 `last_used_at`、`rename` 改用 `UPDATE` |
| `composeApp/src/sqliteMain/sqldelight/com/asd/plume/db/Topic.sq` | `topic.last_used_at` 列、`markUsed` / `rename` 查询、`insertOrReplace` 不含该列 |
| `composeApp/src/sqliteMain/kotlin/com/asd/plume/data/SchemaUpgrade.kt` | 建表语句含 `last_used_at`；启动时幂等为老库补列（`PRAGMA table_info` + `ALTER TABLE`） |
| `harmony/shared/src/ohosMain/kotlin/com/asd/plume/data/OhosRepositories.kt` | 鸿蒙 `FileTopicRepository`：5 列持久化，兼容旧 3 / 4 列记录 |
| `composeApp/src/commonMain/kotlin/com/asd/plume/ui/wiki/WikiListScreen.kt` | 第一行筛选、`recentNetworks` 排序、`NetworkPickerSheet` 抽屉、选择与 `markUsed` 调用 |
| `composeApp/src/commonMain/kotlin/com/asd/plume/ui/wiki/WikiPageScreen.kt` | 页面归属网络时 `markUsed`（「最近归属」） |

### 最近使用的记录与存储

```kotlin
// composeApp/src/commonMain/kotlin/com/asd/plume/domain/Topic.kt
data class Topic(
    val id: String,
    val name: String,
    val description: String = "",
    val createdAt: Long = 0L,
    val lastUsedAt: Long = 0L   // 最近一次被打开/使用的时间（毫秒）
)

interface TopicRepository {
    fun observeTopics(): Flow<List<Topic>>
    suspend fun ensure(name: String, description: String = ""): Topic
    suspend fun rename(id: String, name: String)
    suspend fun delete(id: String)
    suspend fun markUsed(id: String)
}
```

```sql
-- composeApp/src/sqliteMain/sqldelight/com/asd/plume/db/Topic.sq
CREATE TABLE topic (
    id           TEXT    NOT NULL PRIMARY KEY,
    name         TEXT    NOT NULL,
    description  TEXT    NOT NULL DEFAULT '',
    created_at   INTEGER NOT NULL,
    last_used_at INTEGER NOT NULL DEFAULT 0
);

markUsed:
UPDATE topic SET last_used_at = ? WHERE id = ?;

rename:
UPDATE topic SET name = ? WHERE id = ?;
```

- **`rename` 必须是 `UPDATE` 而不是 `INSERT OR REPLACE`**：`insertOrReplace` 的列集合里没有 `last_used_at`，
  走 REPLACE 会把该行删掉重插，最近使用时间被重置为默认 `0`，网络改名后就会从第一行消失。
- **老库升级**：`SchemaUpgrade.ensure(driver)` 先执行 `CREATE TABLE IF NOT EXISTS`，再用 `addColumnIfMissing`
  （`PRAGMA table_info` 判断列是否存在 → `ALTER TABLE ... ADD COLUMN last_used_at INTEGER NOT NULL DEFAULT 0`）幂等补列。
  Android / iOS / Desktop 三个容器工厂在创建驱动后各调用一次（`AndroidAppContainer.kt:20` / `IosAppContainer.kt:15` / `DesktopAppContainer.kt:27`）。
- **鸿蒙没有 SQLDelight**：`FileTopicRepository` 把每条网络写成 5 列 `id / name / description / createdAt / lastUsedAt`；
  `load()` 兼容旧格式——3 列（`id / name / createdAt`）、4 列（多了 `description`），5 列才有 `lastUsedAt`（缺省 `0L`）。
- **内存实现**：`InMemoryTopicRepository.markUsed` 只改内存中的 `lastUsedAt`，不落盘；它是预览与注入用实现，
  鸿蒙实际用的是 `FileTopicRepository`（`OhosRepositories.kt:40`）。

### 排序与筛选

```kotlin
// composeApp/src/commonMain/kotlin/com/asd/plume/ui/wiki/WikiListScreen.kt:341
internal fun recentNetworks(topics: List<Topic>, pages: List<WikiPage>, limit: Int = 3): List<Topic> =
    topics
        .map { topic ->
            val latestPageAt = pages.filter { it.topicId == topic.id }.maxOfOrNull { it.updatedAt } ?: 0L
            topic to maxOf(topic.lastUsedAt, latestPageAt)
        }
        .sortedWith(
            compareByDescending<Pair<Topic, Long>> { it.second }
                .thenByDescending { it.first.createdAt }
                .thenBy { it.first.name }
        )
        .take(limit)
        .map { it.first }
```

- **排序键取两者较大值**：`lastUsedAt` 覆盖「打开过这个网络」，页面 `updatedAt` 覆盖「没打开但一直在往里写」，
  两者一致时才退化到 `createdAt` 倒序（保证全新安装时顺序稳定，而不是随机）。
- **文档计数只统计非 Overview 页面**：`docPages = pages.filter { it.kind != PageKind.Overview }`，
  `pagesPerNetwork = docPages.groupingBy { it.topicId }.eachCount()`；`unassignedCount = pagesPerNetwork[null] ?: 0`。

```kotlin
// composeApp/src/commonMain/kotlin/com/asd/plume/ui/wiki/WikiListScreen.kt:331
internal const val UnassignedNetworkId = "__unassigned__"

// composeApp/src/commonMain/kotlin/com/asd/plume/ui/wiki/WikiListScreen.kt:358
@Composable
internal fun NetworkPickerSheet(
    topics: List<Topic>,
    selectedTopicId: String?,
    totalCount: Int,
    unassignedCount: Int,
    pagesPerNetwork: Map<String?, Int>,
    onSelect: (String?) -> Unit,
    onCreateNew: () -> Unit,
    onDismiss: () -> Unit
)

// composeApp/src/commonMain/kotlin/com/asd/plume/ui/wiki/WikiListScreen.kt:538
@Composable
internal fun NetworkFilterRow(
    recentTopics: List<Topic>,
    selectedTopicId: String?,
    entryText: String,
    entrySelected: Boolean,
    onPickRecent: (Topic) -> Unit,
    onOpenPicker: () -> Unit
)
```

- **三个 state 的分工**：`selectedTopicId == null` 是「全部网络」，`UnassignedNetworkId` 是「未归属」，
  其余字符串是真实网络 id。抽屉回调 `onSelect(String?)` 因此能同时表达这三种选择，不需要额外枚举。
- **入口文案与高亮是派生值**：`pickerEntryText` / `pickerEntrySelected` 由 `selectedTopicId`、`selectedTopic`、`recentTopics` 算出，
  不额外存状态，避免抽屉关闭后文案与实际筛选不一致。
- **抽屉内搜索是本地状态**：`var query by remember { mutableStateOf("") }`（不用 `rememberSaveable`），
  每次打开都是干净的列表；`sortedTopics` 与 `filteredTopics` 都 `remember` 缓存，避免每帧重排。
- **选中即记录**：`selectNetwork` 统一处理「设置 id → 清空标签 → 真实网络则 `markUsed`」，
  `markUsed` 在 `rememberCoroutineScope()` 里异步落库，不阻塞点击反馈。
- **顺序快照 + 声明式提升（2026-12-02 交互修正）**：`recentSnapshot` 只在页面首次拿到非空 `topics` 时算一次
  （`LaunchedEffect(topics) { if (recentSnapshot == null && topics.isNotEmpty()) … }`），
  所以点三个之一只写 `markUsed`、这一行不重排；选到快照外的网络时**不改快照**，
  交给 `promotedRecent` 这一层「展示期提升」把当前选中项临时放到最前：

```kotlin
// composeApp/src/commonMain/kotlin/com/asd/plume/ui/wiki/WikiListScreen.kt
val promotedRecent: List<Topic> = run {
    val snapshot = recentSnapshot ?: return@run recentTopics
    val selectedId = selectedTopicId ?: return@run snapshot
    if (selectedId == UnassignedNetworkId || snapshot.any { it.id == selectedId }) {
        return@run snapshot
    }
    val picked = topics.firstOrNull { it.id == selectedId } ?: return@run snapshot
    (listOf(picked) + snapshot).take(3)
}
```

  真顺序仍以 `lastUsedAt` 为准，**重新进入页面**（`recentSnapshot` 重新为 null）时刷新。
  不在点击回调里改快照，是为了避开 `markUsed → topics 流发射 → LaunchedEffect 重跑` 的重组时序抖动。
- **全量入口与网络 chip 的视觉区分**：`NetworkFilterRow` 用 `FlowRow` 排布（`@OptIn(ExperimentalLayoutApi::class)`），
  「全部网络」是描边胶囊 `NetworkPickerPill`（`Surface` + `BorderStroke` + 旋转 90° 的箭头图标），
  与实心 `TopicChip` 形成「筛选值 vs 打开选择器」的区分；窄屏放不下时 chips 自动换行、胶囊落到下一行，
  不会被 `LazyRow` 那样裁掉半截文字（2026-12-02 由 `LazyRow` 改 `FlowRow`，并去掉会在换行时留在上一行尾部的竖分隔线）。

## 数据流

```
用户点最近 chip / 抽屉选项 / 新建网络 / 进 3D / 详情页归属
        │
        ▼
selectedTopicId（null=全部 / "__unassigned__"=未归属 / 网络 id）
        │
        ├── 真实网络 id ──▶ TopicRepository.markUsed(id) ──▶ Topic.lastUsedAt = nowMillis()
        │                                                   ├─ SQLDelight: UPDATE topic SET last_used_at
        │                                                   └─ 鸿蒙: 记录文件 5 列持久化
        │
        ▼
TopicRepository.observeTopics() ──Flow──▶ topics
WikiRepository.observePages()  ──Flow──▶ pages
        │
        ▼
recentNetworks(topics, docPages, limit = 3)   // max(lastUsedAt, 页面最大 updatedAt) 降序
        │
        ├──▶ NetworkFilterRow：最近 3 个 chip + 全量入口（文案三态）
        └──▶ body 过滤：全部 / 未归属(topicId == null) / 指定网络 → 再按 tag 过滤 → updatedAt 倒序
```

## 边界与未实现

- **最近使用条数是硬编码的 3**：`recentNetworks(..., limit = 3)` 传入常量，未做设置项或按屏宽自适应。
- **没有独立的「最近使用」表**：只存单个时间戳，不做使用频次加权、不做时间窗口衰减；清空数据库即回到「按创建时间倒序」的初始顺序。
- **「最近使用」没有单元测试**：`recentNetworks` 是 `internal` 纯函数，但目前只有编译 + 离屏渲染取证，
  没有像 `WikiGraphBuilder` 那样的单测覆盖（含平局、无页面、超过 3 个网络等分支）。**这是已知缺口**，补测应直接测这个纯函数。
- **抽屉不支持重命名 / 删除网络**：网络上没有管理入口，`TopicRepository.rename/delete` 目前只有实现与测试，UI 未接。
- **抽屉搜索只匹配名称与描述**，不搜网络内文档内容；也不支持多选网络（筛选仍是单选）。
- **未归属不是真正的网络**：它没有 `Topic` 记录，因此不能进 3D、也没有描述与新建能力；计数来自 `topicId == null` 的文档。
- **鸿蒙 `lastUsedAt` 兼容旧记录但不会回填**：旧 3 / 4 列记录读出来 `lastUsedAt = 0L`，最近使用排序靠页面 `updatedAt` 兜底。

## 验证方式

- 编译 / 单测（`t1` 交付时实测）：`:composeApp:desktopTest` 46 个用例全绿（0 failures / errors）、`:androidApp:assembleDebug` BUILD SUCCESSFUL。
  （`t2` 合入 Markdown 用例后同一任务共 89 个用例，见 [markdown-editor.md](markdown-editor.md)。）
- **老库升级实测**：用真实旧库 `~/.plume/plume.db`（升级前无 `topic.last_used_at`）启动桌面端，
  确认 `SchemaUpgrade` 自动补列、8 条 `topic` 数据不丢、网络仍可正常筛选。
- 交互走查（Compose `ImageComposeScene` 离屏渲染，480×820，8 个网络场景）：
  第一行只出现最近 3 个网络；入口 chip 三态文案；抽屉内搜索 / 计数 / 选中态 / 未归属 / 新建入口；
  输出为 `docs/screenshots/` 下三张截图。本会话锁屏无法做真机点击，故用同一 Compose 渲染器离屏取证。
- 逻辑一致性（人工核对代码）：`selectNetwork` 的「切网络清标签、切标签保留网络」与改造前一致；
  进 3D 时 `UnassignedNetworkId` 被替换为 `null`，不会把哨兵传给 `WikiOrbitScreen`。
- 待补：`recentNetworks` 的纯函数单测（排序键、平局、limit、无页面网络），见「边界与未实现」。

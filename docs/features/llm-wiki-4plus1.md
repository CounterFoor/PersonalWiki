# llm-wiki 4+1 视图

参考实现：`lucasastorian/llmwiki`（Python / FastAPI / MCP / Next.js）。
本项目：Kotlin Multiplatform + Compose Multiplatform（Android / iOS / Desktop / HarmonyOS）。
视图选用 Kruchten 的 4+1：**逻辑 / 进程 / 开发 / 物理** 四个视图，加 **场景** 视图串起它们。

---

## 1. 逻辑视图（Logical View）

关注「系统由哪些职责单元组成、它们之间怎么协作」。

```mermaid
graph TD
  subgraph UI["UI 层 · ui/wiki"]
    L[WikiListScreen 列表+搜索]
    P[WikiPageScreen 页面详情]
    G[WikiGraphScreen 图谱]
    T[WikiLintScreen 体检]
    M[MarkdownBody 渲染]
  end

  subgraph Domain["领域规则 · wiki"]
    MD[WikiMarkdown 解析<br/>frontmatter / 脚注 / 链接]
    GB[WikiGraphBuilder<br/>正文 → 图]
    LT[WikiLint 规范检查]
    SE[WikiSearch 分块检索]
    MO[WikiModels 数据模型]
  end

  subgraph Data["数据访问"]
    WR[WikiRepository 接口]
    IM[InMemoryWikiRepository]
    SQ[SqlDelightWikiRepository]
  end

  subgraph Store["持久化"]
    Q[Wiki.sq<br/>wiki_page / wiki_source / wiki_edge]
  end

  L --> WR
  P --> WR
  G --> WR
  T --> WR
  L --> SE
  P --> M
  P --> MD
  T --> LT
  G --> GB
  WR -.实现.-> IM
  WR -.实现.-> SQ
  SQ --> Q
  GB --> MD
  LT --> GB
  SE --> MO
  GB --> MO
```

关键约束：

- `wiki` 包**不依赖 Compose、不依赖 SQLDelight**，可在任何源集编译（这也是鸿蒙能直接复用的原因）。
- `WikiGraphBuilder`、`WikiLint`、`WikiSearch`、`WikiMarkdown` 都是纯函数/无状态对象；状态只在 `WikiRepository` 与 UI。
- 四种命中语义（`MatchKind`）属于领域概念，UI 只负责显示标签。

## 2. 进程视图（Process View）

关注「运行时发生了什么、并发现象在哪、写入如何保持一致」。

```mermaid
sequenceDiagram
  participant U as 用户
  participant UI as Compose UI
  participant R as WikiRepository
  participant MD as WikiMarkdown
  participant GB as WikiGraphBuilder
  participant DB as SQLite

  U->>UI: 打开「百科」
  UI->>R: observePages / observeSources / observeGraph
  R->>DB: selectAllPages / selectAllSources / selectAllEdges
  DB-->>R: 行数据
  R-->>UI: StateFlow 首次值
  Note over R: init 时 seedIfEmpty + reload<br/>reload 内全量重算边

  U->>UI: 写入页面
  UI->>R: writePage(path, content)
  R->>MD: parse(path, content)
  MD-->>R: WikiPage
  R->>DB: upsertPage
  R->>GB: build(pages, sources)
  GB-->>R: WikiGraph（含新边、悬空引用）
  R->>DB: deleteAllEdges + insertEdge ×N
  R-->>UI: 新的 StateFlow 值
```

要点（都是有意为之）：

- **写后重算**：边不是增量维护的，每次写入都重算整张图再落库；图是纯函数，重算成本与页面数线性相关，换来「永不出现脏边」。
- **并发**：读写都切到 `Dispatchers.Default`；写操作串行进入同一个 repository，`StateFlow` 只在新值算完后发出。
- **UI 是纯消费方**：四个屏幕都只 `collectAsState` 仓库的 flow，没有本地可变图状态。
- **鸿蒙**：`ComposeArkUIViewController` 在本平台主线程跑 Compose，`InMemoryWikiRepository` 用 `MutableStateFlow` 提供同一套契约。

## 3. 开发视图（Development View）

关注「代码怎么组织、模块边界怎么划」。

```mermaid
graph LR
  subgraph commonMain["composeApp/src/commonMain"]
    APP[App.kt 路由分发]
    NAV[navigation/Navigator]
    DI[di/AppContainer]
    WIKI[wiki/* 领域与规则]
    UIW[ui/wiki/* 四个屏幕 + MarkdownBody]
    BAR[ui/components/AppBottomBar]
  end

  subgraph sqliteMain["composeApp/src/sqliteMain"]
    SQL[data/SqlDelightWikiRepository]
    SQ[Wiki.sq + Note.sq]
  end

  subgraph androidMain["androidMain"]
    AA[data/AndroidAppContainer<br/>MainActivity]
  end
  subgraph iosMain["iosMain"]
    IA[data/IosAppContainer<br/>MainViewController]
  end
  subgraph desktopMain["desktopMain"]
    DA[data/DesktopAppContainer<br/>DesktopSchemaUpgrade]
  end
  subgraph harmony["harmony/shared（独立构建）"]
    HO[srcDir 复用 commonMain/kotlin<br/>ohosMain: MainArkUIViewController]
  end

  APP --> NAV
  APP --> DI
  APP --> UIW
  APP --> BAR
  UIW --> WIKI
  DI --> WIKI
  sqliteMain --> WIKI
  AA --> sqliteMain
  IA --> sqliteMain
  DA --> sqliteMain
  AA --> commonMain
  IA --> commonMain
  DA --> commonMain
  harmony --> commonMain
```

分层规则（review 时可据此判断改动是否越界）：

1. `commonMain/wiki` 不 import `androidx.compose.*` / `app.cash.sqldelight.*`。
2. `commonMain/ui` 只调 `WikiRepository` 接口，不碰 driver。
3. 平台装配只在各自的 `*AppContainer` 里构造 driver；`commonMain` 里 `DefaultAppContainer` 默认用内存实现。
4. `sqliteMain` 只能被 apple/android/desktop 三个源集 `dependsOn`，**不能**进 `commonMain`——鸿蒙不编译它。

## 4. 物理视图（Physical View）

关注「部署形态：库文件落在哪、哪些进程在跑」。

```mermaid
graph TB
  subgraph Phone["Android 设备 / 模拟器"]
    A_APK[androidApp-debug.apk] --> A_DB[(app private dir<br/>personalwiki.db)]
  end
  subgraph IPhone["iOS 设备 / 模拟器"]
    I_APP[PersonalWiki.app<br/>ComposeApp.framework] --> I_DB[(沙盒 Documents<br/>personalwiki.db)]
  end
  subgraph PC["Windows / macOS / Linux"]
    D_APP[desktop JVM 进程] --> D_DB[(~/.personalwiki/personalwiki.db)]
  end
  subgraph HM["HarmonyOS 设备 / 模拟器"]
    H_HAP[entry-default-unsigned.hap<br/>libkn.so + libskikobridge.so] --> H_MEM[(内存仓库<br/>进程退出即丢)]
  end
```

| 平台 | 渲染 | 数据落点 | 验证方式 |
| --- | --- | --- | --- |
| Android | Compose / Skia | `AndroidSqliteDriver`（私有目录） | `:androidApp:assembleDebug` |
| iOS | Compose / Skia | `NativeSqliteDriver`（沙盒） | 需 macOS，未验证 |
| Desktop | Skia / JVM | `JdbcSqliteDriver`（`~/.personalwiki`） | `:composeApp:run` + 截图 |
| HarmonyOS | CPF-KMP-CMP fork（CMP 1.9.2） | 内存 | `harmony/` 编译 + DevEco 打包 + 模拟器运行 |

Windows 开发机额外依赖：JDK 21、Android SDK（compileSdk 37）、DevEco Studio 26.0.1.290（鸿蒙）。

## 5. 场景视图（Scenarios）

用四条端到端场景把上面四个视图绑在一起。

### 5.1 首次打开百科

```mermaid
sequenceDiagram
  participant U as 用户
  participant L as WikiListScreen
  participant R as SqlDelightWikiRepository
  participant B as WikiGraphBuilder
  U->>L: 点击「百科」Tab
  L->>R: observePages/sources/graph
  R->>R: seedIfEmpty（6 页 + 3 源）
  R->>B: build(pages, sources)
  B-->>R: 9 节点 / 17 边
  R->>R: insertEdge ×17
  R-->>L: 总览卡 + 分组列表
```

### 5.2 打开一页并顺着引用走

`WikiPageScreen` 同时给出三种关系：本页引用的源（脚注）、相关页面（跨链）、被引用（反链）。示例页 `concepts/kmp.md` 渲染出「引用来源 [1] kotlin-multiplatform.pdf · p.3」与「被引用：KMP 与 Flutter 对比」。

### 5.3 体检 → 修页面 → 错误消失

`legacy-notes.txt` 从未被脚注引用 → lint 报 `source.uncited`（warn）。在任意页面加一条 `[^1]: legacy-notes.txt, p.1` 并重建图后，该条提醒消失。

### 5.4 图谱定位孤立页

`WikiGraphScreen` 的节点列表展示全部节点与边；`WikiLint` 的 `page.orphan` 用来发现只有出边、没有入边的页面（总览与计划页豁免）。

---

## 视图之间的关系

- **逻辑 ↔ 开发**：逻辑视图里的每个职责单元，在开发视图里都能落到一个确切文件（见 `llm-wiki.md` 的「代码设计」表）。
- **逻辑 ↔ 进程**：每次写入都是「解析 → 落库 → 重算图 → 推流」这条固定链路，逻辑视图里的纯函数在这里被串起来。
- **进程 ↔ 物理**：同一条链路在四个平台上只有 driver 不同（内存 / Android / Native / JDBC），其余代码完全共享。
- **场景**：四条场景各自只穿过上面三个视图一次，用来验证视图没有被写漏。

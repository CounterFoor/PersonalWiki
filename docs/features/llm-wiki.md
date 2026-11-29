# llm-wiki：AI 维护的个人维基（KMP 移植）

> 参考实现：[lucasastorian/llmwiki](https://github.com/lucasastorian/llmwiki)（Python + FastAPI + MCP + Next.js）。
> 本项目把它的**核心语义**移植到 Kotlin Multiplatform + Compose Multiplatform，覆盖 Android / iOS / Desktop / HarmonyOS 四个平台。

## 目标

- 把个人知识库从「一堆笔记」升级成「AI 可以持续维护的维基」：**页面（markdown）+ 源文件（PDF/DOCX/网页）+ 引用 + 跨链 + 引用图**。
- 页面规范由 `lint` 强制：frontmatter 四必填字段、正文不写 H1、每页至少一个可视化、引用必须是 markdown 脚注。
- 所有跨页关系（`[^1]: paper.pdf, p.3` 与 `[KMP](concepts/kmp.md)`）在写入时解析成图的边，读页面时能直接看到「本文引用」「相关页面」「被引用」。

## 与参考实现的对应关系

| llmwiki（Python / Web） | 本项目（KMP） | 说明 |
| --- | --- | --- |
| `mcp/tools/guide.py` 的 `GUIDE_TEXT` | `wiki/WikiLint.kt` + 本文档「页面规范」 | 参考实现用提示词约束 AI，本项目把同一份规范落成**可执行的 lint 规则** |
| `api/services/references.py` | `wiki/WikiMarkdown.kt`（`citations` / `parseCitationTarget` / `links` / `resolveLink`） | 脚注与跨链解析，正则与边界规则逐条对齐 |
| `api/services/graph.py` | `wiki/WikiGraphBuilder.kt` | 由页面正文推导节点与边，纯函数、可重复计算 |
| `shared/sqlite_migrations/0001_baseline.sql` | `wiki/WikiModels.kt` + `sqliteMain/sqldelight/.../Wiki.sq` | `documents` 拆成 `wiki_page` / `wiki_source` 两张表，`document_references` 落成 `wiki_edge` |
| `document_chunks` + FTS 搜索 | `wiki/WikiSearch.kt` | 内存分块（`CHUNK_SIZE = 280`）匹配，保留 `Note / SourceAndNote / Annotated / Source` 四种命中语义 |
| `search(query="uncited" / "stale")` | `WikiLint` 的 `source.uncited` / `page.stale` | 体检页直接列出，不需要记查询参数 |
| Web 端页面树 / 图谱视图 | `ui/wiki/WikiListScreen` / `WikiGraphScreen` | 手写 Canvas 圆环布局，不引入画布依赖 |
| MCP 工具（供 Claude 调用） | `WikiRepository` 接口 | 移动端不跑 MCP Server，仓库接口就是 AI 可调用的能力面 |
| 高亮 / 批注 / 课程测验 / OCR | `SourceDocument.annotationsText` + 批注搜索 | 只保留「批注参与搜索」这一核心，其余见「边界与未实现」 |

## 用户可见行为

1. 底部导航新增 **百科** Tab：总览枢纽卡 + 按 `PageKind`（总览 / 计划 / 概念 / 实体 / 对比 / 其他）分组的页面列表。
2. 搜索框一次检索**页面正文、源文件正文、源文件批注**；命中的源会标出「来源+笔记 / 仅笔记 / 有批注」。
3. 点进页面：渲染标题、frontmatter 摘要、正文（`##` 分节、列表、代码块、表格、引用块，任务字形 ☐ / ◐ / ☑ / ⚠）、脚注来源、相关页面、被引用、本文引用的源。
4. 顶栏 **图谱**：页面与源文件两个圆环，边数/节点数统计，下方可点开任意节点。
5. 顶栏 **体检**：把 lint 结果分成「错误（必须修）」与「提醒（维护债）」，逐条给出路径与原因。

## 代码设计

### 领域与规则（`composeApp/src/commonMain/kotlin/com/asd/plume/wiki/`）

| 文件 | 关键类型 / 函数 | 职责 |
| --- | --- | --- |
| `WikiModels.kt` | `WikiPage`、`PageKind.of(path)`、`SourceDocument`、`ReferenceType{Citation,CrossRef}`、`ReferenceEdge`、`WikiNode`、`WikiGraph`（`node/backlinks/forwardLinks`、`sourceId(filename)`）、`LintSeverity`、`LintFinding`、`SearchScope`、`MatchKind`、`SearchHit` | 纯数据模型，无 Compose 依赖 |
| `WikiMarkdown.kt` | `splitFrontmatter`、`parseFrontmatterBlock`、`Frontmatter.missingFields`、`citations`、`parseCitationTarget`、`citationUsages`、`links`、`resolveLink`、`parse`、`hasVisual`、`hasH1` | markdown / YAML 子集的解析器 |
| `WikiGraphBuilder.kt` | `build(pages, sources)`、`impactSurface`、`orphans`、`uncitedSources` | 正文 → 图（纯函数） |
| `WikiLint.kt` | `run(pages, sources, graph)`、`errors`、`warnings` | 页面规范检查 |
| `WikiSearch.kt` | `search(pages, sources, query, scope, annotatedOnly)` | 分块检索与片段生成 |
| `WikiRepository.kt` | `interface WikiRepository`、`InMemoryWikiRepository` | 仓库契约 + 内存实现（鸿蒙/预览） |
| `SampleWiki.kt` | `pages()`、`sources()` | 首次启动灌入的示例维基（6 页 + 3 源） |

### UI（`ui/wiki/`）

| 文件 | 关键 Composable | 说明 |
| --- | --- | --- |
| `MarkdownBody.kt` | `MarkdownBody(body)`、`mdBlocks(body)` | 轻量 markdown 渲染：`MdBlock.{Heading,Paragraph,Bullet,Code,Table,Quote}` |
| `WikiListScreen.kt` | `WikiListScreen(...)` | 列表 + 搜索 + 分组 + 顶栏入口 |
| `WikiPageScreen.kt` | `WikiPageScreen(repository, path, ...)` | 页面详情 + 引用/链接/反链 |
| `WikiGraphScreen.kt` | `WikiGraphScreen(...)` | Canvas 圆环图 + 节点列表 |
| `WikiLintScreen.kt` | `WikiLintScreen(...)` | 体检结果 |

### 持久化（`sqliteMain`）

- `Wiki.sq` 三张表：`wiki_page`（`path` 主键）、`wiki_source`（`id` 主键、`filename` 唯一）、`wiki_edge`（`source_id, target_id, ref_type, page_no` 复合主键）。
- `data/SqlDelightWikiRepository.kt`：启动时读全表 → `WikiGraphBuilder.build` → **全量重算边**（写入即重建，简单且与纯函数图一致）；写操作在 `Dispatchers.Default`。
- 平台装配：`createAndroidAppContainer` / `createIosAppContainer` / `createDesktopAppContainer` 各建一个 `SqlDriver`，笔记与维基共用同一个库文件。

### 导航与装配

- `navigation/Navigator.kt`：`Screen` 新增 `Wiki`、`WikiPage(path)`、`WikiGraph`、`WikiLint`；`Screen.tab()` 让嵌套页归属到「百科」Tab。
- `ui/components/AppBottomBar.kt`：三个 Tab（笔记 / 百科 / 设置）。
- `di/AppContainer.kt`：`interface AppContainer { noteRepository; wikiRepository; settings }`。

## 数据流

```
markdown 文本 ──WikiMarkdown.parse──▶ WikiPage
                                       │
源文件 ─────────────────────────▶ SourceDocument
                                       │
                          WikiGraphBuilder.build
                                       ▼
                                   WikiGraph ──▶ WikiLint / WikiSearch / UI
                                       │
                            SQLDelight wiki_edge（写后全量重建）
```

写入路径：`WikiRepository.writePage(path, content)` → 解析成 `WikiPage` → 落 `wiki_page` → 重算 `wiki_edge` → 推 `observeGraph`。

## 页面规范（lint 规则码）

| 规则码 | 级别 | 含义 |
| --- | --- | --- |
| `frontmatter.missing` / `.title` / `.description` / `.date` | error | 缺 frontmatter 或缺必填字段 |
| `frontmatter.date.format` | error | `date` 不是 `YYYY-MM-DD` |
| `frontmatter.tags` | warn | tags 少于 2 个 |
| `markdown.h1` | warn | 正文写了 H1（标题由 UI 渲染） |
| `visual.missing` | warn | 没有 mermaid / 表格 / SVG / `$…$` |
| `citation.dangling` / `link.dangling` | error | 脚注指向不存在的源 / 链接指向不存在的页 |
| `page.orphan` | warn | 除总览与计划页外没有任何入边 |
| `source.uncited` | warn | 源文件从未被任何页面脚注引用 |
| `page.stale` | warn | 引用的源比页面更新 |

## 边界与未实现

- **没有做**：PDF/DOCX 解析与 OCR、网页剪藏扩展、MCP Server（移动端无进程级工具调用面）、课程与测验、高亮标注入库（只保留 `annotationsText` 参与搜索）。
- **边是全量重算**：页面规模很大时应改成按影响面增量更新（`impactSurface` 已提供一跳到二跳的影响集合，可复用）。
- **搜索是内存分块匹配**：没有 FTS5 索引与分词，中文按子串匹配。
- **鸿蒙侧仍是内存仓库**：`harmony/` 只编译 `commonMain`，`InMemoryWikiRepository` 顶上；SQLDelight 无 ohos 产物。
- **桌面老库升级**：库文件已存在时不重建 schema，改为 `SchemaUpgrade.ensure(driver)` 幂等补表 / 补列
  （`topic`、`wiki_page.topic_id` 等，见 [architecture.md](../architecture.md#3-数据层)）；正式方案应换成 SQLDelight migration。

## 验证方式

- 单测（`desktopTest`，共 89 例；维基相关 32 例）：
  - `wiki/WikiMarkdownTest`（8）frontmatter、脚注、链接解析、可视化探测；
  - `wiki/WikiGraphBuilderTest`（8）示例维基断言 **17 条边 = 7 条引用 + 10 条跨链**、无悬空、反链数、孤立页、未引用源、影响面；
  - `wiki/WikiLintTest`（6）示例无 error、缺字段/悬空/无可视化/日期格式；
  - `wiki/WikiSearchTest`（6）页面+源命中、scope 过滤、仅批注命中、片段含关键词；
  - `data/SqlDelightWikiRepositoryTest`（4）灌入示例、写页后边生效、删页后边消失且 lint 报 error、搜索命中。
- 端到端：桌面 `:composeApp:run` 截图见 `docs/screenshots/desktop-wiki-list.png`、`desktop-wiki-page.png`、`desktop-wiki-graph.png`、`desktop-wiki-lint.png`（2026-11-26 界面重构后的版本）。
- 回归：`:androidApp:assembleDebug`、`harmony/` 的 `:shared:compileKotlinOhosArm64`。

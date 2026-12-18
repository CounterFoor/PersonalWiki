# 引用图谱：3D 知识网络小图 + 全屏

> 状态：✅ 已实现（2026-12-18，桌面实测中文 / 英文两版截图）。

## 目标

把「引用图谱」页顶部的静态平面图升级为可拖拽查看的 **3D 知识网络小图**：节点名称与文档信息可见，旁边有全屏按钮可把 3D 图谱铺满窗口沉浸查看；点击节点在侧边「节点信息」面板显示文档信息，并可跳转到文档。

## 用户可见行为

- 进入「引用图谱」（侧栏底部 / `Ctrl+Shift+G` / 菜单「知识 → 引用图谱」），页面顶部为「3D 知识网络」卡：
  - 左上：标题 + 副标题「拖动旋转 · 点击节点查看文档信息」；
  - 右上：图例（页面 = 靛蓝点，源文件 = 琥珀点）与「全屏」按钮（带展开图标）；
  - 卡片内左侧是 3D 网络画布：深靛到近黑的径向底、发光节点、节点下方悬浮名称标签（文档标题或源文件名），拖动鼠标旋转视角；鼠标悬停在节点时指针反馈；
  - 卡片内右侧「节点信息」面板：未选中时提示「点击星图里的任意节点，查看它对应的文档、分类与引用关系。」；选中节点后显示标题、路径、kind 徽标、引用数 / 被引用数，页面节点有「打开文档」按钮（跳转 wiki 页面），源文件节点提示「源文件节点没有可打开的页面」；底部显示「N 个节点 · M 条边」。
- 点「全屏」：3D 网络铺满整个内容区（隐藏外层标题与说明卡），左上角出现返回箭头（退出全屏），右侧仍保留节点信息面板。退出后回到原列表布局。
- 卡片下方仍是原有内容：图例（页面 / 源文件）、统计徽章（N 节点 · M 边）、阅读说明、节点列表（点击行打开对应 wiki 页面或提示源文件）。
- 全屏 / 普通模式都随主题、语言（中文 / English）切换。

## 代码设计

| 文件 | 内容 |
| --- | --- |
| `composeApp/src/commonMain/kotlin/com/asd/plume/ui/wiki/WikiNetwork3D.kt`（新） | 轻量 3D 网络渲染组件：将 `WikiGraph` 节点投影到三维球/球壳上（`remember` 一次性生成坐标），用 `Canvas` 画发光节点（径向渐变）、边与名称标签；`pointerInput` 拖动改变 `rotX / rotY`（限制俯仰），点击命中（屏幕距离阈值）回调 `onNodeClick(nodeId)`；支持 `interactive`、紧凑高度（小图 ~430dp）与全屏两种布局；颜色沿用页面 / 源文件两色图例与深靛底 |
| `composeApp/src/commonMain/kotlin/com/asd/plume/ui/wiki/WikiGraphScreen.kt` | 改为 `WikiGraphScreen(repository, onBack, onOpenPage)`：新增 `selectedNode`、`fullscreen` 状态；顶部卡 `Graph3DCard` 内嵌 `WikiNetwork3D` + `NodeInfoPanel`；「全屏」切换为全宽布局（`Box` 内 `WikiNetwork3D` + 返回 + 右侧面板）；节点点击 → `selectedNode`；「打开文档」→ `onOpenPage(node.path)`；其余保留：搜索外筛选、节点列表、说明文案；文案全部 `I18n.t` |
| `DesktopWorkspace.kt` | `DesktopTool.Graph` → `WikiGraphScreen(repository = container.wiki, onBack = { tool = null }, onOpenPage = { openPage(it) })`（打开文档后退出工具页进入 wiki 详情） |
| `AppIcons.kt` | 新增 `AppIconKind.Expand`（全屏按钮图标） |

## 数据流

```
WikiGraphScreen(repository) → repository.observeGraph()（节点 / 边 / dangling）
  → remember(graph) 计算 3D 坐标（按 kind / 度数定半径与大小）
  → Canvas 每帧按 rotX/rotY 投影并绘制 → 按深度排序（远 → 近）
点击：屏幕点 → 最近命中节点（< 阈值）→ selectedNode = node
拖动：dragAmount → rotY += dx*0.008, rotX += dy*0.008（coerceIn）
「打开文档」：onOpenPage(node.path) → DesktopWorkspace.openPage(path) → 选中 wiki 详情
```

## 边界

- 3D 图为伪 3D（球面分布 + 旋转投影，非物理仿真）；节点数很多（> 60）时会退化为可读性优先的简化布局，不做力导向迭代。
- 名称标签有避让与隐藏策略（节点过密时部分标签在拖动后仍可能重叠）；全屏仅覆盖应用内容区（不进入系统全屏）。
- 源文件节点不可打开页面（仅提示）。
- 与旧「3D 知识网络」（`WikiOrbitScreen`，`Ctrl+Shift+O` / 侧栏「3D 知识网络」）是两个入口：引用图谱小图属于图谱页；Orbit 是独立沉浸立方体视图。

## 验证方式

- `compileKotlinDesktop` 通过；`desktopTest` 33 suites / 261 tests / 0 failures。
- 桌面实测（2026-12-18，1440×900）：中文 / 英文「引用图谱」页：3D 小图 + 图例 + 全屏按钮 + 节点信息面板正常渲染，节点标签可见（截图 `.tools/g1-graph.png`、`.tools/g2-graph-en.png`）。
- 桌面实测（2026-12-18 23:36，真实鼠标）：在 3D 画布空白处按下并拖动 260×70px → 节点与标签整体转到新视角（拖动前后截图哈希不同，`.tools/g4-graph.png` → `.tools/g4-graph-rot.png`）。
- 桌面实测：点击「知识库总览」节点 → 该节点出现高亮圆环，右侧「节点信息」显示 页面/总览 徽标、标题、`overview.md`、简介、标签、6 引用 / 0 被引用 与「打开文档」按钮（截图 `.tools/g4-graph-node.png`）；点「全屏」进入沉浸 3D 网络（左上「退出全屏」、右上图例、右侧节点信息面板，截图 `.tools/g4-graph-fs.png`），再点「退出全屏」返回原列表页。
- 未点击验证：「打开文档」按钮跳转（代码路径 `onOpenPage(node.path)` → `activate(DesktopTab.Page)`，与节点列表行一致）。

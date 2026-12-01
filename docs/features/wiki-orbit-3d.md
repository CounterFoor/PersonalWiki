# 知识网络 3D 沉浸视图（Wiki Orbit）

> 需求来源：用户需求——「知识网络支持点击后进入一个沉浸式页面，并且里面应该是一个类似 3D 视图，很多个节点形成一个立方体结构，当用户旋转界面时，这个立方体的结构也能够跟着一起旋转，并且里面每个节点都对应一个文档，点击某个节点就能直接跳转到对应文档里去」。

## 目标

- 把「引用图」从 2D 圆环升级为可旋转的 3D 立方体，给用户空间感与沉浸感。
- 每个节点 = 一篇百科页，点击直接进入该页；拖拽旋转整个立方体，松手后缓慢自转。
- 纯 Compose Canvas 实现（不引入 3D 引擎），三端（Android / iOS / Desktop / HarmonyOS）共用同一份代码。

## 用户可见行为

| 交互 | 行为 |
| --- | --- |
| 百科列表点「进入 3D 知识网络」卡片 | 进入当前知识网络的 3D 视图；顶部显示网络名与描述 |
| 拖拽 | 立方体与节点一起绕 Y 轴（左右）与 X 轴（上下，±63°）旋转 |
| 松手 | 恢复缓慢自转（`0.0016 rad/帧`），拖动期间暂停 |
| 点节点 | 跳转到对应百科页（44dp 命中半径，取最近节点） |
| 空网络 | 居中提示「这个知识网络还没有文档」 |
| 图例 | 脚注引用（青色）/ 跨页链接（紫色）/ 文档数量 |

## 代码设计

文件：`composeApp/src/commonMain/kotlin/com/asd/plume/ui/wiki/WikiOrbitScreen.kt`

```kotlin
@Composable
fun WikiOrbitScreen(
    repository: WikiRepository,
    topics: List<Topic>,
    topicId: String?,
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit,
)
```

### 数据准备

| 步骤 | 实现 |
| --- | --- |
| 取页面 | `pages.filter { topicId == null \|\| it.topicId == topicId }`（含总览页） |
| 取边 | `repository.observeGraph()` 的 `edges`，仅保留两端都在当前节点集内的边 |
| 布点 | `cubePositions(count)`：26 个立方体壳点（±1 组合），按 `abs(x)+abs(y)+abs(z)` 排序（角 → 棱中点 → 面心）；节点数超过壳点数时复用并乘 0.84 内缩 |

### 数学

```kotlin
private data class Vec3(val x: Float, val y: Float, val z: Float)

private fun rotate(p: Vec3, yaw: Float, pitch: Float): Vec3   // 先绕 Y，再绕 X
private fun perspective(z: Float): Float = 1.35f - z * 0.32f  // 近大远小
private fun project(p: Vec3, center: Offset, radius: Float): Projected
```

### 渲染顺序

1. 背景：`Brush.radialGradient(0xFF1A2144 → 0xFF090C14, radius = 1800f)`。
2. 立方体线框：12 条「邻近」连线（`abs(dx)+abs(dy)+abs(dz)==1`），`0xFF6C7CFF`、alpha 0.12、随深度微调。
3. 引用边：`Citation` → `0xFF7EE3FF` 宽 1.8；`CrossRef` → `0xFFB6A6FF` 宽 1.1；alpha 由两端平均深度决定（0.12–0.48）。
4. 节点：按页面类型着色，半径 `9 + (scale-0.55)*11` dp，外圈 2.1× 光晕 + 0.34× 白芯。
5. 标签：`rememberTextMeasurer()` + `drawText`，`maxWidth = size.width * 0.32f`，深色底浅字。

深度排序：所有图元按 `z` 从远到近绘制，保证遮挡关系自然。

### 手势

```kotlin
detectDragGestures(
    onDrag = { _, drag ->
        yaw += drag.x * 0.0075f
        pitch = (pitch + drag.y * 0.006f).coerceIn(-1.1f, 1.1f)
        dragging = true
    },
    onDragEnd = { dragging = false }
)
```

自转在 `LaunchedEffect` 里用 `withFrameNanos` 累计帧数，`dragging` 时跳过。

### 接线

| 文件 | 变化 |
| --- | --- |
| `navigation/Navigator.kt` | `data class WikiOrbit(val topicId: String?) : Screen`；`tab()` 归到 `Screen.Wiki` |
| `App.kt` | 收集 `topicRepository.observeTopics()`；`WikiListScreen(onOpenOrbit = { navigator.push(Screen.WikiOrbit(it)) })`；新增 `is Screen.WikiOrbit -> WikiOrbitScreen(...)` 分支 |
| `ui/wiki/WikiListScreen.kt` | 搜索框下方新增整行入口卡片 `OrbitEntryCard`（图标 + 「进入 3D 知识网络」 + 说明 + 箭头），按当前网络过滤；hero 只保留「图谱 / 体检」 |
| `desktopMain/main.kt` | `PLUME_START=orbit` 直接打开（截图/演示用） |

## 数据流

```
TopicRepository.observeTopics() ─→ 当前网络（id/name/description）
WikiRepository.observePages()  ─→ 过滤出该网络页面 ─→ cubePositions 布点
WikiRepository.observeGraph()  ─→ 引用边（Citation/CrossRef）──→ Canvas 绘制
点击节点 ─→ onOpenPage(path) ─→ navigator.push(Screen.WikiPage(path))
```

## 边界与未实现

- 只有「壳点」布局：节点很多时会内缩复用位置，超过 26 个后重叠明显；后续可换 Fibonacci 球面分布。
- 没有缩放（pinch）、没有「聚焦某节点」的镜头动画。
- 标签文字在深度很浅时仍绘制，节点密集时会互相遮挡；后续可按 `z` 阈值隐藏远景标签。
- 立方体线框是装饰，不承载语义（不代表层级）。

## 验证方式

| 项 | 方式 |
| --- | --- |
| 编译 | `:composeApp:compileKotlinDesktop` / `:androidApp:assembleDebug` / `harmony/:shared:compileKotlinOhosArm64` |
| 交互 | 桌面 `PLUME_START=orbit`，拖拽旋转、点击节点进入对应页面 |
| 视觉 | `docs/screenshots/desktop-wiki-orbit.png`（6 节点、立方体线框、引用边与图例） |
| 回归 | `:composeApp:desktopTest` 89 例 |

## 入口与系统栏（2026-12-02 修订）

- **入口**：最初只在 `WikiHero` 右上角放了一个 `3D` 小按钮，实测用户找不到（与「图谱 / 体检」并列、无说明文字）。现改为搜索框下方的整行卡片 `OrbitEntryCard`：圆形图标底 + 标题「进入 3D 知识网络」+ 说明「所有文档立成一座立方体，拖动旋转、点节点进入」+ 右箭头；`WikiHero` 里的 3D 小按钮已移除。
- **系统栏避让**：沉浸页要全屏背景，因此顶部信息行加 `statusBarsPadding()`、底部图例加 `navigationBarsPadding()`。修订前标题会被状态栏裁掉（真机截图可见），修订后「全部知识网络 + 说明 + 返回」完整显示。
- **验证**：HarmonyOS 模拟器 `hdc install -r` 后，从百科页点入口卡片进入 3D，标题、6 个节点、13 条边与底部图例均正常；桌面 `:composeApp:compileKotlinDesktop` 通过。

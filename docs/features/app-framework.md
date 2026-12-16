# 特性设计：应用框架与导航

## 目标

让「页面 + 依赖 + 返回」三件事在共享层一次写好，四个平台只提供宿主入口，不重复实现导航与装配。

## 用户可见行为

- 启动进入「笔记」列表页；底部两个 Tab：笔记 / 设置。
- 从列表点「+」或某条笔记进入编辑页，编辑页有返回、保存、（编辑态）删除。
- 系统返回键 / 手势：有上一层则出栈，栈空则交给系统。
- 主题跟随设置即时切换，无需重启。

## 代码设计

| 文件 | 职责 |
| --- | --- |
| `composeApp/src/commonMain/kotlin/com/asd/plume/App.kt` | 根 Composable：读主题 → 建 `Navigator` → `BackHandler` → `when(screen)` 分发 |
| `.../navigation/Navigator.kt` | `Screen` 密封接口 + 返回栈实现 |
| `.../di/AppContainer.kt` | 依赖装配：`noteRepository` + `settings` |
| `.../ui/components/AppBottomBar.kt` | 底部 Tab（`NavigationBar`，图标用文字 "▤" / "⚙"，不引图标库） |

```kotlin
sealed interface Screen {
    data object Notes : Screen
    data object Settings : Screen
    data class NoteEditor(val noteId: String?) : Screen   // null = 新建
}

class Navigator(initial: Screen = Screen.Notes) {
    val current: Screen          // 栈顶
    val canGoBack: Boolean
    fun push(screen: Screen)
    fun pop(): Boolean
    fun switchTab(screen: Screen) // 清空栈后压入，用于底部 Tab
}
```

- **为什么手写导航**：只有三个页面、无深层级与参数序列化需求，引 navigation-compose 会带来额外版本耦合（CMP 与 androidx 版本必须严格对齐），手写 30 行即可，还天然支持 Compose Multiplatform 全平台。
- **为什么 `NoteEditor(noteId: String?)`**：新建与编辑共用一个页面，`null` 表示新建，避免两份几乎相同的 UI。
- **依赖注入用构造参数而非注解框架**：`DefaultAppContainer(noteRepository, settings)` 显式可注入，平台入口传持久化实现、预览与鸿蒙用默认的内存实现；没有反射，Native 平台零成本。

## 数据流

```
平台入口 (MainActivity / MainViewController / main.kt)
   └─ DefaultAppContainer(repository, AppSettings)
        └─ App(container)
             ├─ AppSettings.themeMode / motion (StateFlow) → PlumeTheme(darkTheme, reducedMotion)
             └─ Navigator(Screen.Notes) → when(screen)
                   ├─ NotesListScreen(repository, onCreateNote, onOpenNote, onSelectTab)
                   ├─ NoteEditorScreen(repository, noteId, onDone)
                   └─ SettingsScreen(settings, onSelectTab)
```

## 边界与未实现

- Navigator 无路由参数序列化、无深链、无状态恢复（进程重建后回到列表页）。
- 无页面转场动画。
- `BackHandler` 来自 `org.jetbrains.compose.ui:ui-backhandler`（CMP 1.9+ 独立 artifact）。

## 验证方式

- `:composeApp:desktopTest` 覆盖仓库与时间格式；导航为纯状态机，随 UI 手测（Android 模拟器 / 鸿蒙模拟器 / 桌面窗口各自截图留档）。
- 返回键行为在 Android 模拟器与鸿蒙模拟器上各验证一次。

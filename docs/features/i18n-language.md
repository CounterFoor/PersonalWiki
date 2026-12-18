# 中英文切换（跨端 i18n）

> 状态：✅ 已实现（2026-12-18）。桌面实测：设置 → 界面语言 → English，顶栏标题 / 菜单 / 侧栏 / 设置 / 笔记 / 资料库 / 引用图谱即时切英文，切回中文正常。

## 目标

跨端（Android / iOS / Desktop / HarmonyOS 共用 `commonMain`）支持**中文 / English** 界面语言，默认跟随系统；用户在「设置 → 界面语言」可手动指定，切换后即时生效（无需重启）。

## 用户可见行为

- 设置页「外观」组新增「界面语言 / Language」三段控件：跟随系统（默认）/ 中文 / English；移动端设置页同样有这一行。说明文案：「跟随系统时按系统语言显示中文或英文。」
- 选择 English 后立刻切换：桌面窗口标题变为 `Plume · Local-first knowledge base`；自绘顶栏 5 个菜单（File / Edit / View / Knowledge / Help）与全部菜单项、侧栏导航与标签小节、列表头与空态、笔记编辑器工具条与状态栏、信息栏、设置页全部行、资料库页、引用图谱（含 3D 子图 / 节点信息 / 全屏）、结构体检、3D 知识网络、移动端笔记列表 / 编辑器 / 百科列表 / 页面 / 体检 / 3D / 设置页 / 格式栏 / Markdown 占位提示。
- 页面 kind 徽标（总览 / 计划 / 概念 / 实体 / 对比 / 其他）与「第 N 页」等动态文案随语言切换。
- 跟随系统时依据系统语言标签：`zh` 开头 → 中文，其余 → English。
- 语言选择当前**仅存于内存**（`AppSettings` 未持久化），重启回到「跟随系统」。

## 代码设计

| 文件 | 内容 |
| --- | --- |
| `composeApp/src/commonMain/kotlin/com/asd/plume/i18n/I18n.kt`（新） | `enum class AppLanguage { System, Chinese, English }`；`enum class UiLanguage { Chinese, English }`；`fun systemUiLanguage()`（`systemLanguageTag().startsWith("zh", ignoreCase = true)` → Chinese，否则 English）；`fun resolveUiLanguage(mode: AppLanguage): UiLanguage`；`object I18n { var language: UiLanguage by mutableStateOf(UiLanguage.Chinese); fun t(zh: String, en: String): String; fun tf(zh, en, vararg args): String }`（`{0}` 占位）；`@Composable fun rememberStrings()` |
| `platform/Platform.kt` + `Platform.android.kt` / `Platform.desktop.kt` / `Platform.ios.kt` | 新增 `expect fun systemLanguageTag(): String`；Android / Desktop = `java.util.Locale.getDefault().toLanguageTag()`；iOS = `(NSLocale.preferredLanguages.firstOrNull() as? String) ?: "en"` |
| `settings/AppSettings.kt` | `private val _language = MutableStateFlow(AppLanguage.System)`；`val language: StateFlow<AppLanguage>`；`fun setLanguage(mode: AppLanguage)` |
| `App.kt` | 收集 `settings.language` → `resolveUiLanguage` → `LaunchedEffect(uiLanguage) { I18n.language = uiLanguage }`（整个共享 UI 立即重组） |
| `desktopMain/main.kt` | 窗口标题本地化；`buildChromeMenus(bus, openNewWindow, shell, lang: UiLanguage)` 中 `fun t(zh, en)` 包裹 5 菜单与全部条目（File / Edit / View / Knowledge / Help） |
| `ui/wiki/WikiModels.kt` | `PageKind(folder, zhLabel, enLabel)`，`val label: String get() = I18n.t(zhLabel, enLabel)` |
| `ui/settings/SettingsScreen.kt`（移动端） | 「外观」组新增「界面语言」行（`SlidingSegmented` 三项）+ 说明；全量字面量接入 `I18n.t` |
| 其余 | `DesktopWorkspace.kt`（18 处）、`DesktopWorkspacePanes.kt`（设置页 / 列表 / 信息栏 / 筛选提示等）、`DesktopNoteEditor.kt`（20 处）、`DesktopWikiPane.kt`（3 处）、`DesktopSourcesScreen.kt`（42 处）、`WikiGraphScreen.kt`（31 处）、`NotesListScreen.kt`、`NoteEditorScreen.kt`、`WikiListScreen.kt`、`WikiPageScreen.kt`、`WikiLintScreen.kt`、`WikiOrbitScreen.kt`、`MarkdownLiveField.kt`、`MarkdownBody.kt`、`AppBottomBar.kt` 均改为 `I18n.t("中文", "English")` |

约定：调用点就近写 `I18n.t("中文原文", "English")`（双语成对，便于查漏）；共享 UI 直接用 `I18n.t`（读 Compose state，切换即重组），组合函数里也可用 `val t = { zh: String, en: String -> I18n.t(zh, en) }`。

## 数据流

```
设置页选 English → settings.setLanguage(AppLanguage.English)
  → _language StateFlow 更新 → App 的 collectAsState 重组
  → resolveUiLanguage → LaunchedEffect 设 I18n.language = English
  → 所有读 I18n.language 的组合函数重组 → 新文案渲染
启动：App 初始 language = System → systemLanguageTag() → UiLanguage → I18n.language
```

## 边界与未实现

- 未持久化语言偏好；重启即回到跟随系统（`AppSettings` 目前所有偏好都不落盘）。
- 未接入 `composeResources` / strings.xml 资源体系；文案以 `I18n.t` 双语对写在各调用点。
- 尚未翻译：`main.kt` 的 CLI 帮助 / `--report` 文本与单实例提示框、`WikiLint.kt` 的 lint 提示、`MarkdownImport` 失败原因、`FileAssociationRegistrar` 状态文本、种子数据/示例内容（用户数据按原语言显示）。
- 日期相对时间（「14 个月前」）仍为中文，英文界面下未本地化。
- iOS / 鸿蒙未编译验证（只依赖 commonMain 的 `I18n` 与各自的 `systemLanguageTag` actual）。

## 验证方式

- `./gradlew.bat :composeApp:compileKotlinDesktop` 通过；`desktopTest` 33 suites / 261 tests / 0 failures。
- 桌面实测（2026-12-18）：设置页切 English → 顶栏 / 侧栏 / 设置页文字即时变英文（窗口标题 `Plume · Local-first knowledge base`）；笔记页（Notes / New Note / 空态）、资料库（Import file 等）、引用图谱（Citation Graph / 3D Knowledge Network / Node info / Fullscreen）截图为英文；切回中文成功。
- 截图：`.tools/g2-settings-en.png`、`.tools/g2-notes-en.png`、`.tools/g2-sources-en.png`、`.tools/g2-graph-en.png`（工作区临时产物，未入库）。
- 移动端（Android / iOS / 鸿蒙）本轮只做了共享代码接入，未上真机、未单独编译 Android/iOS 目标；桌面端编译与 `desktopTest` 已通过。

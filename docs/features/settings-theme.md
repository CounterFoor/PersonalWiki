# 特性设计：设置与主题

## 目标

提供最小的"外观 + 信息"入口：主题三选即时生效，关于页暴露版本、运行平台与技术栈，方便四端排障。

## 用户可见行为

- 底部「设置」Tab 进入；分三块：外观 / 存储 / 关于。
- **外观**：主题三选（跟随系统 / 浅色 / 深色），点选即生效，无"保存"按钮；桌面设置页另有一行「减少动态效果」三选（跟随系统 / 开启 / 关闭），开启后转场直接切换、头图静止、按下不再缩放（见 [ui-polish.md](ui-polish.md)）。
- **存储**：明确告知当前持久化状态（内存 or SQLDelight）与后续计划，避免用户误以为数据已上云。
- **关于**：App 名、版本号 0.1.0、运行平台（Android 显示 `Android 16 (API 36)`、鸿蒙显示 `HarmonyOS`、桌面显示 `Desktop`…）、技术栈、共享层说明。

## 代码设计

| 文件 | 职责 |
| --- | --- |
| `.../settings/AppSettings.kt` | `enum class ThemeMode { System, Light, Dark }` + `enum class MotionPreference { System, On, Off }` + `theme` / `motion` 两条 `StateFlow` + `setThemeMode()` / `setMotion()` |
| `.../ui/settings/SettingsScreen.kt` | 品牌卡（`BrandSurface` 靛蓝底板 + 白色纸飞机）与三个分区；分组卡用 `AppCard` |
| `.../ui/theme/Theme.kt` | `PlumeTheme(darkTheme, reducedMotion, content)`，明暗两套 `ColorScheme` 的色板取自应用图标（`Brand` 五色 + `PlumePalette` 语义色），并经 `LocalReducedMotion` 下发减少动态偏好，见 [ui-design-system.md](ui-design-system.md) |
| `.../platform/Platform.kt` | `expect val platformName: String`（各平台 actual） |
| `.../App.kt` | 把 `themeMode` 映射成 `darkTheme` 布尔：`System → isSystemInDarkTheme()` |

- **偏好不进 UI 层**：`AppSettings` 是普通类（只依赖 coroutines），Compose 侧用 `collectAsState` 订阅；将来换 DataStore 只改这个类。
- **主题即时生效**：`PlumeTheme` 包住整个 `App` 内容，`darkTheme` 变化触发重组，无需重建 Activity。
- **减少动态效果**：`motion` 经 `MotionPreference` + `systemReducedMotion()`（expect/actual，Android 读系统 `ANIMATOR_DURATION_SCALE`，其余平台默认 `false`）解析为 `reducedMotion` 布尔后传给 `PlumeTheme`，组件用 `LocalReducedMotion` 读取。
- **平台名走 `expect/actual`** 而非运行时反射：Native 平台无反射成本，且返回值可精确到系统版本。

## 边界与未实现

- 主题与动态偏好都**不持久化**：`AppSettings` 存在内存里，重启回到「跟随系统」。接 SQLDelight 或 DataStore 时在 `setThemeMode` / `setMotion` 追加写入、构造时读回即可，调用方不变。
- 无语言切换、无字号缩放、无动态取色（Material You）。

## 验证方式

- Android 模拟器：设置页显示「运行平台 Android 16 (API 36)」，切换深色后列表同步变暗。
- 鸿蒙模拟器：设置页显示「运行平台 HarmonyOS」。
- 桌面窗口：设置页可正常渲染与切换。
- 2026-12-16 桌面静态验收（打包产物，`PLUME_START=settings`，1440×900）：主题分段与「减少动态效果」分段（跟随系统 / 开启 / 关闭）均正常渲染；桌面被锁屏，点击切换未做交互级验证，见 [ui-polish.md](ui-polish.md) §六。

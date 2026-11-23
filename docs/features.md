# 特性清单

状态标记：✅ 已实现并验证 ｜ 🧪 已实现待验证 ｜ ⏳ 计划中

## 应用框架

| 特性 | 说明 | 状态 |
| --- | --- | --- |
| 依赖装配 | `AppContainer` 统一注入仓库与设置，平台入口可替换实现 | ✅ |
| 导航 | `Screen` + `Navigator` 手写返回栈，支持系统返回键 | ✅ |
| 底部 Tab | 笔记 / 设置双 Tab | ✅ |
| 主题 | 跟随系统 / 浅色 / 深色，即时生效 | ✅ |

## 笔记

| 特性 | 说明 | 状态 |
| --- | --- | --- |
| 列表 | 按更新时间倒序，显示标题、摘要、标签、相对时间 | ✅ |
| 搜索 | 按标题 / 内容 / 标签过滤（列表页顶部输入框） | ✅ |
| 新建 / 编辑 | 标题 + 内容，标题非空才可保存 | ✅ |
| 删除 | 列表卡片直接删除 | ✅ |
| 示例数据 | 首启动灌入 3 条示例笔记 | ✅ |

## 数据持久化

| 特性 | 说明 | 状态 |
| --- | --- | --- |
| 统一 schema | SQLDelight 2.4.1，`note` 表三端共用 | ✅ |
| Android 持久化 | `AndroidSqliteDriver`，应用私有目录 | 🧪（APK 构建通过，待真机复验） |
| iOS 持久化 | `NativeSqliteDriver`，沙盒内 | 🧪（需 macOS + Xcode 验证） |
| Desktop 持久化 | `JdbcSqliteDriver`，`~/.personalwiki/personalwiki.db` | ✅（单测覆盖） |
| 鸿蒙持久化 | 目前仍用内存实现（SQLDelight 无 ohos 产物） | ⏳ |

## 平台

| 平台 | 启动 | 打包 | 备注 |
| --- | --- | --- | --- |
| Android | ✅ | ✅ | API 36 模拟器端到端验证 |
| Desktop（Windows） | ✅ | — | 480x820 窗口 |
| HarmonyOS | ✅ | ✅ | HarmonyOS 6.1.1(24) 模拟器；未签名 HAP 可装，真机需签名 |
| iOS | 🧪 | 🧪 | 工程与 framework 就绪，需 macOS + Xcode 首次验证 |

## 后续路线

1. 鸿蒙侧持久化（自建 ohos SQLite 绑定，或 fork SQLDelight 驱动）。
2. 标签体系与双链（`[[note]]` 语法 + 反链面板）。
3. Markdown 渲染与编辑预览。
4. 全文搜索（SQLite FTS）、导出与备份。
5. 云同步（冲突合并策略待定）。

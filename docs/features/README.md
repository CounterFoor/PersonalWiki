# 特性文档索引

本目录存放**特性设计文档**：每个特性一份，包含「用户可见行为 + 代码设计」两部分，便于实现、测试与评审对齐。
总体架构（分层、模块拓扑、构建矩阵）在上一级的 [architecture.md](../architecture.md)。

| 文档 | 覆盖范围 | 状态 |
| --- | --- | --- |
| [app-framework.md](app-framework.md) | 依赖装配、导航与返回栈、底部 Tab、应用入口 | ✅ |
| [notes.md](notes.md) | 笔记列表、搜索过滤、新建 / 编辑 / 删除、相对时间 | ✅ |
| [editor-mode-switch.md](editor-mode-switch.md) | 编辑 / 预览模式条；编辑区内的 Typora 式所见即所得（语法符号在非光标行隐藏）、回车续列表、括号配对、格式栏与快捷键（见文末「所见即所得编辑」） | ✅ 桌面实机走查通过（261 tests）；Android / 鸿蒙未重编 |
| [markdown-editor.md](markdown-editor.md) | 端侧 Markdown 编辑 / 预览、语法矩阵、富文本渲染、插入图片与 `ImageStore` 契约（四端实现矩阵） | ✅（iOS 插入待接入） |
| [harmony-image-picker.md](harmony-image-picker.md) | 鸿蒙端插入图片：PhotoViewPicker → 沙箱复制 → `image://` 引用（Kotlin / C++ / ArkTS 三层桥接） | ✅ 代码 + HAP 构建通过，待真机选图验证 |
| [persistence.md](persistence.md) | SQLDelight schema、三端驱动、首启动种子、重启不丢 | ✅（鸿蒙 ⏳） |
| [settings-theme.md](settings-theme.md) | 设置页、主题模式、偏好持久化现状 | ✅ |
| [windows-desktop.md](windows-desktop.md) | Windows 桌面适配的平台入口与打包：自绘顶栏菜单（2026-12-15 前为 AWT 原生 `MenuBar`）、快捷键、三平台数据目录与迁移、剪贴板分享、jpackage 打包与 jlink 模块（外壳能力见下一行） | ✅ 便携版已验证 |
| [windows-desktop-shell.md](windows-desktop-shell.md) | Windows 桌面外壳：系统托盘与关闭三态、单实例与 `.md` 转发、文件关联（HKCU 六键 / 便携版 `.cmd` / 回滚）、Win10 兼容与 DPI、PC 交互范式（窗口记忆 / 右键菜单 / 拖拽 / 状态栏 / 可拖拽分栏与宽度记忆 / 多标签页），含 32 条决策与验收走查记录 | ✅ 已实现（t9/t10 复验通过，216 tests） |
| [desktop-workspace.md](desktop-workspace.md) | 桌面三栏工作区：左导航 / 中列表 / 右详情 + 可开关信息栏、自动选中、草稿与拖拽通道、可拖拽分栏与宽度记忆、多标签页、与手机端 Navigator 的分界（`isDesktopPlatform`） | ✅ 已实现（216 tests） |
| [platforms.md](platforms.md) | Android / iOS / Desktop / HarmonyOS 接入与打包 | ✅（iOS 🧪） |
| [llm-wiki.md](llm-wiki.md) | AI 维护的个人维基（llmwiki 移植）：页面规范、脚注/跨链解析、引用图、lint、搜索 | ✅（鸿蒙内存 ⏳） |
| [llm-wiki-4plus1.md](llm-wiki-4plus1.md) | 维基特性的 4+1 视图：逻辑 / 进程 / 开发 / 物理 / 场景 | ✅ |
| [ui-design-system.md](ui-design-system.md) | 设计令牌（配色取自应用图标）、自绘图标、公共组件、各屏幕视觉重构与动效 | ✅ |
| [ui-polish.md](ui-polish.md) | 界面精修：品牌配色对齐图标、动效令牌（时长 / 缓动 / 按压缩放）、方向感知的页面转场、交互反馈规范、`ReducedMotion`、`SlidingSegmented` | ✅ 已实现（216 tests；桌面四屏截图已重拍，真机交互走查待补） |
| [topics.md](topics.md) | 知识网络（Topic）与文档标签（Tag）：网络隔离图谱空间、文档多标签归类、两级筛选 | ✅ |
| [wiki-network-picker.md](wiki-network-picker.md) | 知识网络筛选：最近使用 3 个 + 全量选择抽屉（搜索 / 未归属 / 新建）、`lastUsedAt` 存储与老库迁移 | ✅ |
| [wiki-orbit-3d.md](wiki-orbit-3d.md) | 知识网络 3D 沉浸视图：可旋转立方体、节点跳转、引用边 | ✅ |
| [citation-graph-3d.md](citation-graph-3d.md) | 引用图谱：页顶 3D 知识网络小图（拖动旋转、节点名称、节点信息面板）+ 全屏 | ✅ 桌面实测（中 / 英） |
| [sources-library.md](sources-library.md) | 资料库：PDF 导入 / 逐页预览 / 重新关联原文件、抽取文本摘录；TXT 查看与编辑保存 | ✅ 桌面实测 |
| [i18n-language.md](i18n-language.md) | 跨端中英文切换：跟随系统 / 中文 / English，桌面与移动端全量界面文案（部分 CLI / lint 文案未译） | ✅ 桌面实测 |
| [harmony-persistence.md](harmony-persistence.md) | 鸿蒙端沙箱文件持久化（OhosStorage + 四个文件仓储） | ✅ |
| [harmony-system-integration.md](harmony-system-integration.md) | 华为账号（Account Kit）、系统分享（Share Kit）、返回键桥接、按钮对比度修复 | ✅ / 分享待真机 |
| [cloud-sync.md](cloud-sync.md) | 云同步：自托管 Node 云服务（server/）、浏览器 PWA（web/）、Compose 应用同步（设置 → 云同步）；账号、LWW 冲突、墓碑删除、协议要点与限制（详见 [cloud-sync-protocol.md](../cloud-sync-protocol.md)） | ✅ 服务/Web 单测 + 桌面端到端用例通过；iOS / 鸿蒙未编译；桌面 GUI 面板未实机手测 |

## 平台矩阵

| 能力 | Android | iOS | Desktop | HarmonyOS |
| --- | --- | --- | --- | --- |
| 共享 UI（commonMain） | ✅ | ✅ | ✅ | ✅ |
| 设计系统（主题令牌 / 自绘图标 / 公共组件） | ✅ | ✅ | ✅ | ✅ |
| 启动验证 | ✅ 模拟器 | 🧪 未验证 | ✅ Windows | ✅ 模拟器 |
| 本地持久化 | ✅ SQLDelight | ✅ 代码就绪 | ✅ SQLDelight | ✅ 沙箱文件 |
| Markdown 编辑 / 预览 | ✅ | ✅ | ✅ | ✅ |
| 插入图片 | ✅ | ⏳ | ✅ | ✅ 代码就绪（待真机选图） |
| 百科（llm-wiki） | ✅ | ✅ 代码就绪 | ✅ | ✅ 文件仓库 |
| 知识网络 / 标签 | ✅ | ✅ 代码就绪 | ✅ | ✅ 文件仓库 |
| 网络筛选：最近使用 + 全量选择器 | ✅ | ✅ 代码就绪 | ✅ | ✅（记录文件 5 列） |
| 3D 沉浸视图 | ✅ | ✅ 代码就绪 | ✅ | ✅ |
| Markdown 编辑 / 预览 | ✅ | ✅ 代码就绪 | ✅ | ✅ |
| 插入图片 | ✅ 系统选择器 | ⏳ 暂不支持（诚实提示） | ✅ 文件选择器 | ✅ 系统相册（PhotoViewPicker） |
| 华为账号 | — | — | — | ✅（待 AGC 配置） |
| 系统分享 | — | — | — | ✅ 面板已验证 |
| 侧滑返回回上层 | ✅ | ✅ | ✅ | ✅ |
| 云同步（Plume Cloud） | ✅ 代码就绪（共用 CloudSyncService + HttpURLConnection 传输） | ✅ 代码就绪（NSURLSession，未编译） | ✅ 端到端用例通过 | ⏳ 传输层未接入（显示「当前平台不可用」） |
| 打包产物 | APK | framework + Xcode 壳 | Windows 便携版 `Plume.exe`（137 MB，内置 JRE）；MSI 需 WiX 3.11 | HAP（未签名可装） |
| 桌面顶栏菜单 / 快捷键 | — | — | ✅ Windows（自绘 `PlumeTitleBar` 的「文件/编辑/视图/帮助」；快捷键总表见 [windows-desktop-shell.md](windows-desktop-shell.md) §3.3） | — |
| 系统托盘 | — | — | ✅ Windows（AWT `SystemTray`；macOS / Linux 未适配，实现见 [windows-desktop-shell.md](windows-desktop-shell.md) §4.1） | — |
| 关闭到托盘（三态 ask / minimize / quit） | — | — | ✅ Windows（无托盘的系统自动退化为「关闭即退出」） | — |
| 窗口几何记忆 / DPI / 多显示器 | —（移动端无窗口） | — | ✅ Windows（AWT 像素 bounds + 工作区校验 + 90% 夹取，跨屏重算最小尺寸；越界恢复 t9 复验通过） | — |
| `.md` 文件关联 + 单实例转发 | — | — | ✅ Windows（HKCU 六键，安装版与便携版共用；`--open` 与裸路径都收；MSI 侧仅 DSL 声明，未构建） | — |
| 拖拽 `.md` 打开 / 右键菜单 / 编辑器状态栏 | — | — | ✅ Windows（拖拽为 AWT `DropTarget`，右键为 Compose 卡片菜单） | — |
| 测试 | ✅ 单元测试 | — | 见 [windows-desktop-shell.md](windows-desktop-shell.md) §9.1（`desktopTest --rerun` **216 tests / 0 failures**，含分栏宽度 5 例与 `NavigatorTest` 3 例） | — |

## 后续路线

1. 鸿蒙数据加密与导出（当前是明文文件；后续可接系统关系型数据库或 SQLCipher）。
2. 双链（`[[note]]` 语法 + 反链面板）与标签管理页（重命名/合并）。
3. Markdown 图片管理：孤儿图片清理、粘贴 / 拖拽导入、图片缩放与对齐；iOS / 鸿蒙接系统选择器。
4. Markdown 解析补测：有序列表序号重复（解析保留前缀）、嵌套列表 / HTML / 表格对齐；`recentNetworks` 的排序分支单测。
5. 全文搜索（SQLite FTS）、导出与备份。
6. 云同步：已支持单账号多设备 LWW 同步（笔记 / 百科页面 / 来源资料 / 知识网络）；后续可做编辑历史、按字段合并与附件同步。

## 文档约定

- 新增特性：在本目录加一份 `<feature>.md`，并在上表登记；同时更新 [architecture.md](../architecture.md) 的模块 / 数据层描述。
- 每份文档固定结构：**目标 → 用户可见行为 → 代码设计（文件与类型）→ 数据流 → 边界与未实现 → 验证方式**。

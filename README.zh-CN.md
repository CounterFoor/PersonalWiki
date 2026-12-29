<div align="center">

<img src="docs/screenshots/readme-icon.png" width="132" alt="羽记 · Plume 应用图标">

# 羽记 · Plume

**本地优先的个人知识库，运行在 Android、iOS、Windows 与 HarmonyOS 上。**
**用 Markdown 记录，用脚注引用与双链连接，让笔记自己长成一张网。**

[English](README.md) · [简体中文](README.zh-CN.md)

[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Compose Multiplatform](https://img.shields.io/badge/Compose%20Multiplatform-1.12.2-4285F4)](https://www.jetbrains.com/compose-multiplatform/)
[![Platforms](https://img.shields.io/badge/platforms-Android%20%7C%20iOS%20%7C%20Windows%20%7C%20HarmonyOS-2E9E8F)](#平台)
[![Desktop tests](https://img.shields.io/badge/desktop%20tests-208%20passing-3DA639)](docs/features/windows-desktop-shell.md)
[![License](https://img.shields.io/badge/许可证-待定-lightgrey)](#许可证)

</div>

![羽记在 Windows 与 HarmonyOS 上的样子](docs/screenshots/readme-gallery.png)

## 为什么做羽记

做这个 App，是因为两件一直在拖累日常记录的事。

一是 [Karpathy 的 llmwiki](https://github.com/lucasastorian/llmwiki)：笔记不该只是越堆越多的碎片。一旦一条笔记
引用了另一条、一页脚注标注了来源，整个知识库就应该像一本维基——有引用、有反向链接、有「谁依赖谁」的图谱，
还有一次体检就能告诉你哪些页面成了孤岛、哪些资料压根没被引用。

二是个人知识库的真实处境：几百条笔记散落在手机、笔记本和平板里，每一条都是知识的一部分，只有和别的连接起来
才算数。靠手工维护这张网，终究会散。

羽记把这两件事合在一起：每条笔记、每个百科页面都可以脚注引用资料或链接到别的页面，App 会把这些关系解析成
一张实时的引用图谱，可以 3D 旋转浏览、按知识网络与标签筛选、一键体检。数据全部本地优先，同一套 Compose UI
跑在四个平台上。

## 功能

| | |
| --- | --- |
| 📝 **笔记** | Markdown 编辑与预览、标签、知识网络、相对时间显示。 |
| 🔗 **百科** | 脚注引用（`[^1]: source.pdf, p.3`）、双链、反向链接，页面 / 资料 / 批注全文检索。 |
| 🕸 **知识网络** | 页面、资料与引用边解析成图谱，另带可旋转的 3D 立方体视图。 |
| 🩺 **体检** | 检查 frontmatter、悬空引用、孤岛页面、未被引用的资料。 |
| 🎨 **设计系统** | 配色取自应用图标、Canvas 自绘图标（不依赖图标库）、浅色 / 深色主题。 |
| 🖥 **Windows 外壳** | 原生菜单栏、快捷键、系统托盘、单实例、`.md` 文件关联、拖放打开、适配 DPI 与多显示器。 |
| 🖼 **插图** | 通过平台 `ImageStore` 插入本地图片（桌面文件对话框、Android 选择器、鸿蒙系统相册）。 |
| 📱 **鸿蒙** | 系统分享、华为账号、系统栏配色，Kotlin 与 ArkTS 之间双向桥接。 |
| ☁️ **云同步** | 自托管 Node.js 云服务（`server/`）+ 浏览器 PWA（`web/`）+ Compose 应用设置页里的「云同步」。笔记、百科页面、资料与知识网络按账号同步，冲突按最后写入胜出。 |

## 平台

| 平台 | 状态 | 亮点 |
| --- | --- | --- |
| **Windows 10 / 11** | ✅ | 便携版 `Plume.exe`（内置 JRE）、托盘与关闭到托盘、`.md` 关联、单实例。 |
| **HarmonyOS** | ✅ | 真机验证：3D 图谱、系统相册选图、系统分享面板、侧滑返回。 |
| **Android** | ✅ | API 26+，已在 API 36 模拟器验证。 |
| **iOS** | 🚧 | framework 与 Xcode 壳工程已就绪，首次验证需要 macOS + Xcode。 |

## 技术栈

| 组件 | 版本 | 说明 |
| --- | --- | --- |
| Kotlin Multiplatform | 2.4.21 | 共享 UI 与业务逻辑 |
| Compose Multiplatform | 1.12.2 | 各平台统一的 Material 3 界面 |
| SQLDelight | 2.4.1 | Android / iOS / 桌面共用同一套 schema |
| AGP / Gradle | 9.5.1 / 9.6.1 | AGP 9 起需拆分库模块与应用壳 |
| 鸿蒙 fork | Kotlin 2.2.21-1.3.0 / CMP 1.9.2-1.3.0 | 独立 Gradle 构建，共享 `commonMain` |

## 快速开始

```bash
# 构建 debug APK -> androidApp/build/outputs/apk/debug/
gradlew.bat :androidApp:assembleDebug

# 在本机直接运行（480x820 窗口，Windows 带原生菜单栏）
gradlew.bat :composeApp:run

# 共享单元测试（JVM 目标）
gradlew.bat :composeApp:desktopTest
```

macOS / Linux 上把 `gradlew.bat` 换成 `./gradlew`。iOS 用 Xcode 打开 `iosApp/iosApp.xcodeproj`
（构建阶段会调用 `:composeApp:embedAndSignAppleFrameworkForXcode`）。鸿蒙是独立的构建：

```bash
cd harmony && ./gradlew.bat :shared:publishDebugBinariesToHarmonyApp
cd ../harmonyApp && hvigorw.bat assembleHap --mode module -p product=default -p buildMode=debug
```

## 桌面版

便携版由下面的 `createDistributable` 生成到 `dist/Plume-win-x64`（双击 `Plume.exe` 即可，免安装、无需另装 JRE）。
因为约 169 MB，**不入库**；想自己打包：

```bash
WIX_PATH="<任一已存在目录>" ./gradlew.bat :composeApp:createDistributable \
  -Pcompose.desktop.application.downloadWix=false
# 产物：composeApp/build/compose/binaries/main/app/Plume/Plume.exe
```

- **三栏**：导航 / 列表 / 详情，三条分隔线都可拖动并记住宽度（`Ctrl+I` 开关右侧信息栏）。
- **标签页**：打开过的笔记或文档留在标签条上，`Ctrl+W` 关闭当前标签。
- **多窗口**：`Ctrl+Shift+N` 再开一个窗口看同一份数据；原生菜单栏只在主窗口，每个窗口有各自的标签与快捷键。
- **数据目录**：`%APPDATA%\ASD\Plume`（老的 `~/.plume` 会在首次启动时自动迁移）。
- **关闭按钮**：可选「询问 / 最小化到托盘 / 退出」，按用户记住。
- **`.md` 关联**：`scripts\associate-windows.cmd /status | /dry-run | /y` 登记，`scripts\unassociate-windows.cmd`
  回滚。安装版由 jpackage 声明关联；如果系统里已有别的默认程序，需要在「打开方式 → 始终使用」里选一次羽记。

## 云同步

仓库自带一套云服务和两个对接它的客户端：

| 部分 | 位置 | 怎么跑 |
| --- | --- | --- |
| 云服务（Node.js ≥ 22.5，零 npm 依赖，SQLite 用 `node:sqlite`） | `server/` | `cd server && npm start`（默认 `http://127.0.0.1:8787`） |
| 浏览器 PWA（可安装、离线优先、IndexedDB） | `web/` | 由云服务直接在根路径 `/` 托管 |
| Compose 应用同步（设置 → 云同步） | `composeApp/src/*Main/kotlin/com/asd/plume/cloud/` | 构建运行应用后，填写服务地址并注册或登录 |

```bash
# 测试
cd server && node --test test/
cd web && node --test test/
gradlew.bat :composeApp:desktopTest          # 含对着真实本地服务跑的端到端用例
```

账号只属于自己部署的那台服务器；同步的数据类型是笔记、百科页面、来源资料与知识网络（图片/附件文件不同步）。
`updatedAt` 较新的一方胜出，删除通过墓碑记录同步。协议见 [docs/cloud-sync-protocol.md](docs/cloud-sync-protocol.md)，
用户可见行为与限制见 [docs/features/cloud-sync.md](docs/features/cloud-sync.md)。

## 目录结构

```
composeApp/                 KMP 共享模块（UI + 业务逻辑 → AAR / framework / JVM 库）
  src/commonMain/kotlin/    App、导航、domain、wiki、markdown、image、ui/*
  src/sqliteMain/           SQLDelight schema 与仓库实现
  src/{android,ios,desktop}Main/
androidApp/                 Android 应用壳（仅清单与打包）
iosApp/                     Xcode 壳工程
harmony/                    鸿蒙 Gradle 构建（fork 版本，共享 commonMain）
harmonyApp/                 DevEco Studio 工程（ArkTS 页面 + NAPI 桥）
server/                     Plume Cloud 云服务（Node.js + SQLite，同时托管 web/）
web/                        浏览器 PWA 客户端，可与同一账号同步
docs/                       架构、特性文档、品牌
scripts/  dist/             Windows 辅助脚本与便携版
```

## 文档

- [总体架构](docs/architecture.md) · [特性文档索引](docs/features/README.md) · [品牌与命名](docs/branding/README.md)
- 值得一读的深入文章：[llm-wiki 移植](docs/features/llm-wiki.md) ·
  [网络选择器](docs/features/wiki-network-picker.md) · [Markdown 编辑](docs/features/markdown-editor.md) ·
  [设计系统](docs/features/ui-design-system.md) · [3D 图谱](docs/features/wiki-orbit-3d.md) ·
  [Windows 桌面](docs/features/windows-desktop.md) · [Windows 桌面外壳](docs/features/windows-desktop-shell.md) ·
  [云同步](docs/features/cloud-sync.md) · [云同步协议](docs/cloud-sync-protocol.md)

## 路线图

- 全文搜索与标签管理页
- 图片管理：iOS / 鸿蒙已可选择，孤儿图片清理待做
- 更聪明的同步合并（编辑历史 / 按字段合并），以及在引用图谱之上引入可选的 AI 辅助
- iOS 在 macOS 上的首次验证

## 参与贡献

欢迎提 issue 与 pull request。项目即将开源，请先了解[文档约定](docs/features/README.md)：
每个特性都要有一份文档，写清行为、代码设计、数据流、边界与验证方式。

## 许可证

许可证尚未选定，会随开源发布一起公布；在此之前请将代码视为「保留所有权利」。

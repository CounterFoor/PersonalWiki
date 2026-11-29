# 鸿蒙本地持久化（文档数据落沙箱）

> 需求来源：用户反馈第 4 条——「文档信息要在鸿蒙系统上持久化，可以定制化使用鸿蒙官方提供的数据库，没必要强制多端统一」。

## 目标

- 鸿蒙端笔记、百科页、话题在**杀掉进程 / 重启应用**后仍然存在。
- 不强制与 Android/iOS/Desktop 共用同一套 SQLite schema：鸿蒙用自己的一层存储实现，接口不变。
- 卸载应用即清除数据，不做云同步。

## 为什么不用 SQLDelight / 鸿蒙 `relationalStore`

- **SQLDelight**：`app.cash.sqldelight` 没有 `ohosArm64/ohosX64` 产物，`harmony/` 只编译 `commonMain` 源码，无法引入。
- **鸿蒙官方关系型数据库**：`relationalStore` 是 ArkTS API，Kotlin 侧调用要跨语言（KSP + akinterop 或自写反射），对本项目当前的四个仓储来说成本远大于收益。
- 结论：鸿蒙侧用**应用沙箱里的记录文件**，把复杂度压在一层 `OhosStorage` 里。等 SQLDelight 提供 ohos 产物时可以无痛替换（仓储接口不变）。

## 代码设计

| 文件 | 内容 |
| --- | --- |
| `harmony/shared/src/ohosMain/kotlin/com/asd/plume/data/OhosStorage.kt` | `object OhosStorage`：`configure(dir)` 由 ArkTS 传入 `context.filesDir`；`read(name)` / `write(name, text)` 用 `fopen/fread/fwrite`（`platform.posix`）；`Records.encode/decode` 做记录编解码（字段分隔 `U+001E`、记录分隔 `U+001D`，写入前把这两个字符替换成空格） |
| `.../data/OhosRepositories.kt` | `FileNoteRepository`（`notes.rec`）、`FileTopicRepository`（`topics.rec`）、`FileWikiRepository`（`wiki-pages.rec`、`wiki-sources.rec`，启动时用 `WikiGraphBuilder` 重建引用图）；`createOhosAppContainer()` 把它们装进 `DefaultAppContainer` |
| `harmonyApp/entry/src/main/ets/pages/Index.ets` | `nativeApi.setStorageDir(getContext(this).filesDir)`，在创建 Compose 控制器**之前**调用 |
| `harmonyApp/entry/src/main/cpp/napi_init.cpp` | `SetStorageDir` 把 JS 字符串转 UTF-8 后调用 Kotlin 导出的 `pwSetStorageDir` |

Record 文件长这样（`topics.rec`）：

```
topic-method␞方法␞学习方法论␞1760000000000␞1762000000000
```

（`␞` = U+001E 字段分隔，`␝` = U+001D 记录分隔。`topics.rec` 每行 5 列：
`id / name / description / createdAt / lastUsedAt`；读取兼容旧 3 列（无 `description`）与 4 列记录，
缺 `lastUsedAt` 时按 `0L` 处理，因此老文件不需要迁移。）

## 数据流

```
ArkTS: Index.ets
   │ nativeApi.setStorageDir(context.filesDir)
   ▼
C++: SetStorageDir → pwSetStorageDir(char*)
   ▼
Kotlin: OhosStorage.configure(dir)
   ▼
FileNoteRepository / FileTopicRepository / FileWikiRepository
   │ 启动：read(rec) → decode → StateFlow
   │ 写入：upsert/delete → encode → write(rec)
   ▼
<filesDir>/notes.rec, topics.rec, wiki-pages.rec, wiki-sources.rec
```

## 已验证

- 模拟器（HarmonyOS 6.1.1 / x86_64）首启后沙箱出现 `topics.rec`（3 列格式时代测得 104 B，现为 5 列）、
  `wiki-pages.rec`（4603 B）、`wiki-sources.rec`（1345 B）。
- 在编辑页点保存后出现 `notes.rec`（592 B，3 条记录）。
- 删掉一条笔记 → 文件变成 2 条记录 → `aa force-stop` 后重新 `aa start`，列表仍是 2 条（被删的那条没有回来），证明读的是文件而不是种子数据。

## 边界与未实现

- 没有事务与并发控制：写入是整文件覆盖，单进程单线程使用足够；异常中断可能丢失最后一次写入。
- 文件没有加密；笔记内容以明文存在应用沙箱内。
- 没有与桌面/移动端的数据互通（各端各自一份库）。

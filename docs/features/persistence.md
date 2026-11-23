# 特性设计：数据持久化（SQLDelight）

## 目标

把内存仓库换成"关了 App 也不丢"的本地数据库，**一份 schema 服务 Android / iOS / Desktop**，同时不破坏鸿蒙侧现有的独立构建。

## 用户可见行为

- 新建 / 编辑 / 删除笔记后重启 App，内容与顺序保持。
- 首次安装后列表里仍有 3 条示例笔记（只灌一次，之后的增删不会被示例覆盖）。
- 笔记数据全部留在本机：Android 在应用私有目录、iOS 在沙盒、Desktop 在用户目录。

## 代码设计

| 文件 | 职责 |
| --- | --- |
| `composeApp/src/sqliteMain/sqldelight/com/personalwiki/db/Note.sq` | 表定义 + `selectAll` / `selectById` / `countAll` / `insertOrReplace` / `deleteById` |
| `.../sqliteMain/kotlin/com/personalwiki/data/SqlDelightNoteRepository.kt` | `NoteRepository` 实现：写库后重查全表推给 `StateFlow`；首启动灌示例 |
| `.../androidMain/.../data/AndroidNoteRepository.kt` | `createAndroidNoteRepository(context)` → `AndroidSqliteDriver` |
| `.../iosMain/.../data/IosNoteRepository.kt` | `createIosNoteRepository()` → `NativeSqliteDriver` |
| `.../desktopMain/.../data/DesktopNoteRepository.kt` | `createDesktopNoteRepository(file)` → `JdbcSqliteDriver`，默认 `~/.personalwiki/personalwiki.db` |

```kotlin
class SqlDelightNoteRepository(driver: SqlDriver) : NoteRepository {
    override fun observeNotes(): Flow<List<Note>>          // MutableStateFlow 缓存
    override suspend fun get(id: String): Note?
    override suspend fun upsert(note: Note)                // insertOrReplace + 重查
    override suspend fun delete(id: String)
}
```

### 三个关键决策

1. **实现放 `sqliteMain`，schema 生成落 `commonMain`**
   SQLDelight 没有 `ohos` 产物；鸿蒙构建只收 `composeApp/src/commonMain/kotlin` 源码，因此实现类必须离开 `commonMain`。
   但插件的生成任务只认顶层源集，所以用 `sqldelight { databases { create("PersonalWikiDb") { srcDirs.setFrom("src/sqliteMain/sqldelight") } } }`
   把 `.sq` 指过去，生成的 `PersonalWikiDb` 接口仍落 `commonMain` 生成目录 —— `sqliteMain` 通过 `dependsOn(commonMain)` 拿到它。
2. **`tags` 存单列、换行分隔**（`private const val TAG_SEPARATOR = "\n"`）
   个人笔记标签量小，避免多一张关联表与联接查询；标签本身不含换行，故分隔安全。
3. **Desktop 先判文件是否存在再建表**
   JDBC 打开连接时就会创建空文件，所以 `val isFreshDatabase = !databaseFile.exists()` 必须在构造驱动之前取；
   仅新库执行 `PersonalWikiDb.Schema.create(driver)`，否则第二次启动 `CREATE TABLE` 会冲突。

### 数据流

```
UI ── upsert/delete ──▶ SqlDelightNoteRepository ──SQL──▶ note 表
                                   │
                                   └─ readAll() ──▶ MutableStateFlow ──▶ observeNotes()
```

- 读写切到 `Dispatchers.Default`，避免阻塞 UI 线程（iOS/Native 上尤其重要）。
- 不在仓库里暴露 SQLDelight 的 `Query` 类型，UI 只依赖 `Flow<List<Note>>`，将来换实现（云同步）不动界面。

## 边界与未实现

- **鸿蒙仍用 `InMemoryNoteRepository`**：SQLDelight 无 ohos 驱动，鸿蒙重启会丢数据。候选方案：自写 ohos SQLite 绑定 / 过渡用 JSON 落盘。
- 无数据库迁移文件（`.sqm`）：后续加字段需补迁移，否则老库升级会失败。
- 无加密（SQLCipher）、无备份导出。
- 偏好设置（主题）仍未持久化，见 [settings-theme.md](settings-theme.md)。

## 验证方式

- `:composeApp:desktopTest` → 14 个用例，其中 `SqlDelightNoteRepositoryTest` 4 个（首启动种子、upsert 置顶、更新不重复、删除）、
  `SqlDelightFilePersistenceTest` 1 个（同一库文件重建仓库实例后仍能读到 → 等价「重启不丢」）。
- 实跑桌面 App 后直接读库确认：`~/.personalwiki/personalwiki.db` 16 KB，3 条示例按 `updated_at` 倒序落库。
- `:androidApp:assembleDebug` 打包通过（APK 11.8 MB）；`harmony: :shared:compileKotlinOhosArm64` 回归通过（共享源码未被污染）。

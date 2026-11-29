package com.asd.plume.data

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver

/**
 * 老库补齐器（幂等）。
 *
 * 背景：SQLDelight 的 `Schema.create` 只在库文件首次创建时执行一次。一旦用户装过旧版本，
 * 后加的 `topic` 表与 `topic_id` 列就不会出现，查询会直接报 `no such table` / `no such column`。
 *
 * 正式做法是 SQLDelight migration（`1.sqm` + `user_version`），这里先用
 * `CREATE TABLE IF NOT EXISTS` + `PRAGMA table_info` 判断后的 `ALTER TABLE` 兜底，
 * 保证三端旧库升级后不丢数据、不缺结构。三端容器启动时都会调用 [ensure]。
 */
internal object SchemaUpgrade {

    private val createStatements = listOf(
        """
        CREATE TABLE IF NOT EXISTS topic (
            id TEXT NOT NULL PRIMARY KEY,
            name TEXT NOT NULL,
            description TEXT NOT NULL DEFAULT '',
            created_at INTEGER NOT NULL,
            last_used_at INTEGER NOT NULL DEFAULT 0
        )
        """.trimIndent(),
        "CREATE UNIQUE INDEX IF NOT EXISTS topic_name ON topic(name)",
        """
        CREATE TABLE IF NOT EXISTS wiki_page (
            path TEXT NOT NULL PRIMARY KEY,
            title TEXT NOT NULL,
            description TEXT NOT NULL,
            page_date TEXT NOT NULL,
            tags TEXT NOT NULL,
            body TEXT NOT NULL,
            updated_at INTEGER NOT NULL,
            has_frontmatter INTEGER NOT NULL DEFAULT 1,
            topic_id TEXT
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS wiki_source (
            id TEXT NOT NULL PRIMARY KEY,
            filename TEXT NOT NULL UNIQUE,
            file_type TEXT NOT NULL,
            page_count INTEGER NOT NULL,
            content TEXT NOT NULL,
            annotations_text TEXT NOT NULL,
            tags TEXT NOT NULL,
            updated_at INTEGER NOT NULL
        )
        """.trimIndent(),
        """
        CREATE TABLE IF NOT EXISTS wiki_edge (
            source_id TEXT NOT NULL,
            target_id TEXT NOT NULL,
            ref_type TEXT NOT NULL,
            page_no INTEGER,
            label TEXT NOT NULL,
            PRIMARY KEY (source_id, target_id, ref_type, page_no)
        )
        """.trimIndent()
    )

    fun ensure(driver: SqlDriver) {
        createStatements.forEach { driver.execute(null, it, 0) }
        addColumnIfMissing(driver, table = "note", column = "topic_id", type = "TEXT")
        addColumnIfMissing(driver, table = "wiki_page", column = "topic_id", type = "TEXT")
        addColumnIfMissing(driver, table = "topic", column = "description", type = "TEXT NOT NULL DEFAULT ''")
        // 「最近使用」时间：老库的 topic 表没有这一列，百科列表按它排序最近 3 个网络
        addColumnIfMissing(driver, table = "topic", column = "last_used_at", type = "INTEGER NOT NULL DEFAULT 0")
    }

    private fun addColumnIfMissing(driver: SqlDriver, table: String, column: String, type: String) {
        val present = driver.executeQuery(
            identifier = null,
            sql = "PRAGMA table_info($table)",
            mapper = { cursor ->
                var found = false
                while (cursor.next().value) {
                    // PRAGMA table_info 的第 2 列（索引 1）是列名
                    if (cursor.getString(1) == column) found = true
                }
                QueryResult.Value(found)
            },
            parameters = 0
        ).value
        if (!present) {
            driver.execute(null, "ALTER TABLE $table ADD COLUMN $column $type", 0)
        }
    }
}

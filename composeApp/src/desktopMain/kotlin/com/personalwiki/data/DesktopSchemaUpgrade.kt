package com.personalwiki.data

import app.cash.sqldelight.db.SqlDriver

/**
 * 桌面端开发期的小型 schema 升级器。
 *
 * 背景：库文件在 `~/.personalwiki/personalwiki.db`，一旦被旧版本创建过（只有 note 表），
 * 后续新增的 wiki 表就不会自动出现。正式项目应改成 SQLDelight migration（`1.sqm` + `user_version`），
 * 这里用幂等的 `CREATE TABLE IF NOT EXISTS` 先保证老库可以直接升级、笔记数据不丢。
 */
internal object DesktopSchemaUpgrade {

    private val statements = listOf(
        """
        CREATE TABLE IF NOT EXISTS wiki_page (
            path TEXT NOT NULL PRIMARY KEY,
            title TEXT NOT NULL,
            description TEXT NOT NULL,
            page_date TEXT NOT NULL,
            tags TEXT NOT NULL,
            body TEXT NOT NULL,
            updated_at INTEGER NOT NULL,
            has_frontmatter INTEGER NOT NULL DEFAULT 1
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

    /** 老库补齐 wiki 三张表；已经是新库时这些语句是无操作。 */
    fun ensureWikiTables(driver: SqlDriver) {
        statements.forEach { driver.execute(null, it, 0) }
    }
}

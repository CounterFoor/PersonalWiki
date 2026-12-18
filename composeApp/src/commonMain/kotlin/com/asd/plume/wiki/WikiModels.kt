package com.asd.plume.wiki

import com.asd.plume.i18n.I18n

/**
 * llmwiki 的核心对象模型在 KMP 侧的对应物。
 *
 * 参考实现里 wiki 页与源文件都存于 `documents` 表（用 `source_kind` 区分），
 * 这里拆成两个 Kotlin 类型，避免用可空字段表达两套语义：
 * [WikiPage] 是 AI/用户共同维护的 markdown 页，[SourceDocument] 是被引用的原始材料。
 */
data class WikiPage(
    /** wiki 根目录相对路径，例如 `concepts/attention.md`（不带前导 `/wiki/`）。 */
    val path: String,
    val title: String,
    val description: String,
    /** `YYYY-MM-DD`，来自 frontmatter 的 `date`。 */
    val date: String,
    val tags: List<String>,
    val body: String,
    val updatedAt: Long,
    /**
     * 页面是否带了 frontmatter。正文在模型里是拆分后的 body，
     * 这个布尔量让 lint 仍能报出「整页没有 frontmatter」这个 error。
     */
    val hasFrontmatter: Boolean = true,
    /** 所属话题 id；null 表示未分类。 */
    val topicId: String? = null
) {
    val slug: String get() = path.substringAfterLast('/').removeSuffix(".md")

    /** 所在目录，根目录页返回空串。 */
    val folder: String get() = path.substringBeforeLast('/', "")

    val kind: PageKind get() = PageKind.of(path)
}

enum class PageKind(val folder: String, private val zhLabel: String, private val enLabel: String) {
    Overview("", "总览", "Overview"),
    Plan("", "计划", "Plan"),
    Concept("concepts", "概念", "Concept"),
    Entity("entities", "实体", "Entity"),
    Comparison("comparisons", "对比", "Comparison"),
    Other("", "其他", "Other");

    val label: String get() = I18n.t(zhLabel, enLabel)

    companion object {
        fun of(path: String): PageKind = when {
            path.equals("overview.md", ignoreCase = true) -> Overview
            path.equals("plan.md", ignoreCase = true) -> Plan
            path.startsWith("concepts/") -> Concept
            path.startsWith("entities/") -> Entity
            path.startsWith("comparisons/") -> Comparison
            else -> Other
        }
    }
}

/** 被引用的原始材料：PDF / DOCX / 网页等。 */
data class SourceDocument(
    val id: String,
    /** 完整文件名，引用脚注里必须写全，例如 `attention-paper.pdf`。 */
    val filename: String,
    val fileType: String,
    val pageCount: Int,
    val content: String,
    /** 用户高亮与批注的汇总文本，供 `scope=annotations` 搜索。 */
    val annotationsText: String,
    val tags: List<String>,
    val updatedAt: Long
)

enum class ReferenceType { Citation, CrossRef }

/** 引用图的一条边：页 → 源（脚注引用）或页 → 页（跨页链接）。 */
data class ReferenceEdge(
    val sourceId: String,
    val targetId: String,
    val type: ReferenceType,
    val page: Int?,
    val label: String
)

data class WikiNode(
    val id: String,
    val title: String,
    val description: String,
    val path: String,
    val sourceKind: SourceKind,
    val pageKind: PageKind?,
    val tags: List<String>
)

enum class SourceKind(val label: String) { Wiki("wiki"), Source("source") }

/** 悬空引用：引用了不存在的源文件名或 wiki 路径。 */
data class DanglingReference(
    val sourceId: String,
    val target: String,
    val type: ReferenceType,
    val page: Int?
)

data class WikiGraph(
    val nodes: List<WikiNode> = emptyList(),
    val edges: List<ReferenceEdge> = emptyList(),
    val dangling: List<DanglingReference> = emptyList()
) {
    fun node(id: String): WikiNode? = nodes.firstOrNull { it.id == id }

    /** 指向 [id] 的边（"Referenced by"）。 */
    fun backlinks(id: String): List<ReferenceEdge> = edges.filter { it.targetId == id }

    /** 从 [id] 出发的边（前向引用）。 */
    fun forwardLinks(id: String): List<ReferenceEdge> = edges.filter { it.sourceId == id }

    companion object {
        const val SOURCE_ID_PREFIX = "src:"
        fun sourceId(filename: String): String = SOURCE_ID_PREFIX + filename.lowercase()
    }
}

enum class LintSeverity { Error, Warn }

data class LintFinding(
    val severity: LintSeverity,
    val code: String,
    val path: String,
    val message: String
) {
    val isError: Boolean get() = severity == LintSeverity.Error
}

enum class SearchScope { All, Source, Annotations }

enum class MatchKind(val label: String) {
    /** 只命中用户批注。 */
    Note("匹配仅来自批注"),

    /** 正文与批注同时命中。 */
    SourceAndNote("正文与批注都命中"),

    /** 命中正文，且该片段有批注。 */
    Annotated("正文命中（片段带批注）"),

    Source("正文命中")
}

data class SearchHit(
    val id: String,
    val title: String,
    val path: String,
    val kind: SourceKind,
    val snippet: String,
    val matchKind: MatchKind
)

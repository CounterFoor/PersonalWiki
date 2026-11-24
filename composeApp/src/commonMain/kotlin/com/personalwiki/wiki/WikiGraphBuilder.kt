package com.personalwiki.wiki

/**
 * 参考实现的 `api/services/references.py` + `api/services/graph.py`：
 * 写入页面时解析脚注引用与跨页链接，落成图的边；读取时能拿到反链与影响面。
 *
 * 所有边都由「页正文」推导，因此是纯函数：同样的 pages + sources 一定得到同样的图，
 * 这一点让 lint 与 UI 都可以安全地重复计算。
 */
object WikiGraphBuilder {

    fun build(pages: List<WikiPage>, sources: List<SourceDocument>): WikiGraph {
        val sourceByFilename = mutableMapOf<String, SourceDocument>()
        for (source in sources) {
            val key = source.filename.lowercase()
            sourceByFilename.getOrPut(key) { source }
            sourceByFilename.getOrPut(key.substringBeforeLast('.')) { source }
        }

        val pageByPath = mutableMapOf<String, WikiPage>()
        for (page in pages) {
            pageByPath[page.path.lowercase()] = page
            pageByPath.getOrPut(page.path.removeSuffix(".md").lowercase()) { page }
        }

        val nodes = buildList {
            for (page in pages) {
                add(
                    WikiNode(
                        id = page.path,
                        title = page.title.ifBlank { WikiMarkdown.fallbackTitle(page.path) },
                        description = page.description,
                        path = page.path,
                        sourceKind = SourceKind.Wiki,
                        pageKind = page.kind,
                        tags = page.tags
                    )
                )
            }
            for (source in sources) {
                add(
                    WikiNode(
                        id = WikiGraph.sourceId(source.filename),
                        title = source.filename,
                        description = "",
                        path = source.filename,
                        sourceKind = SourceKind.Source,
                        pageKind = null,
                        tags = source.tags
                    )
                )
            }
        }

        val edges = mutableListOf<ReferenceEdge>()
        val dangling = mutableListOf<DanglingReference>()

        for (page in pages) {
            val parsed = WikiMarkdown.parse(page.path, page.body)
            for (citation in parsed.citations) {
                val target = sourceByFilename[citation.filename.lowercase()]
                if (target == null) {
                    dangling += DanglingReference(
                        sourceId = page.path,
                        target = citation.filename,
                        type = ReferenceType.Citation,
                        page = citation.page
                    )
                } else {
                    edges += ReferenceEdge(
                        sourceId = page.path,
                        targetId = WikiGraph.sourceId(target.filename),
                        type = ReferenceType.Citation,
                        page = citation.page,
                        label = citation.filename
                    )
                }
            }
            for (link in parsed.links) {
                val target = resolvePage(link, pageByPath)
                if (target == null) {
                    dangling += DanglingReference(
                        sourceId = page.path,
                        target = link,
                        type = ReferenceType.CrossRef,
                        page = null
                    )
                } else {
                    edges += ReferenceEdge(
                        sourceId = page.path,
                        targetId = target.path,
                        type = ReferenceType.CrossRef,
                        page = null,
                        label = target.title
                    )
                }
            }
        }

        return WikiGraph(nodes = nodes, edges = edges.distinct(), dangling = dangling)
    }

    private fun resolvePage(link: String, pageByPath: Map<String, WikiPage>): WikiPage? {
        val normalized = WikiMarkdown.normalizePath(link)
        if (normalized.isBlank()) return null
        val candidates = listOf(
            normalized.lowercase(),
            (if (normalized.endsWith(".md")) normalized else "$normalized.md").lowercase()
        )
        return candidates.firstNotNullOfOrNull { pageByPath[it] }
    }

    /**
     * 影响面：谁引用了这个节点，以及这些页又被谁引用。
     * 对应参考实现「写完一页后返回受影响页」的行为，深度限制为 1 跳以控制移动端开销。
     */
    fun impactSurface(graph: WikiGraph, nodeId: String): List<WikiNode> {
        val direct = graph.backlinks(nodeId).map { it.sourceId }.toSet()
        val secondHop = direct.flatMap { id -> graph.backlinks(id).map { it.sourceId } }.toSet()
        return (direct + secondHop)
            .filter { it != nodeId }
            .mapNotNull { graph.node(it) }
            .distinctBy { it.id }
    }

    /** 没有任何入边的 wiki 页（总览与计划页除外）。 */
    fun orphans(graph: WikiGraph): List<WikiNode> {
        val referenced = graph.edges.filter { it.type == ReferenceType.CrossRef }.map { it.targetId }.toSet()
        return graph.nodes.filter {
            it.sourceKind == SourceKind.Wiki &&
                it.pageKind != PageKind.Overview &&
                it.pageKind != PageKind.Plan &&
                it.id !in referenced
        }
    }

    /** 被上传但从未被任何页脚注引用的源文件。 */
    fun uncitedSources(graph: WikiGraph): List<WikiNode> {
        val cited = graph.edges.filter { it.type == ReferenceType.Citation }.map { it.targetId }.toSet()
        return graph.nodes.filter { it.sourceKind == SourceKind.Source && it.id !in cited }
    }
}

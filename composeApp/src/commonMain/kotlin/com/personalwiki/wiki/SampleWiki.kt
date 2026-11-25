package com.personalwiki.wiki

/**
 * 首次启动时灌入的示例维基：既是 UI 的演示数据，也是 lint / 搜索的验收样本。
 * 内容遵循 llmwiki 的页面规范（frontmatter、脚注引用、跨页链接、每页一个可视化），
 * 主题选「个人知识管理」本身，避免出现与本应用实现相关的说明文字。
 */
object SampleWiki {

    private const val BASE_TIME = 1_763_000_000_000L
    private const val DAY = 86_400_000L

    fun sources(): List<SourceDocument> = listOf(
        SourceDocument(
            id = "src-second-brain",
            filename = "building-a-second-brain.pdf",
            fileType = "pdf",
            pageCount = 42,
            content = """
                把信息变成可用的知识，需要一条稳定的流水线：捕获（Capture）、组织（Organize）、提炼（Distill）、表达（Express）。
                捕获阶段只做一件事——把值得留下的东西放进同一个收件箱，不急着分类。
                组织阶段用 PARA：项目（Projects）、领域（Areas）、资源（Resources）、归档（Archives），按「行动相关性」而不是主题摆放。
                提炼阶段的核心是渐进式摘要：先留原文，再一次次把自己真正需要的那一小段留下。
            """.trimIndent(),
            annotationsText = "收件箱要先于分类存在，否则会卡在「该放哪」上",
            tags = listOf("知识管理", "para"),
            updatedAt = BASE_TIME
        ),
        SourceDocument(
            id = "src-smart-notes",
            filename = "how-to-take-smart-notes.pdf",
            fileType = "pdf",
            pageCount = 18,
            content = """
                卡片盒笔记法把笔记分成三类：闪念笔记、文献笔记、永久笔记。
                闪念笔记只求快速落地，当天必须处理；文献笔记记录来源与自己的转述；永久笔记用完整句子写成，可独立阅读。
                永久笔记之间靠链接形成网络，价值来自连接而不是堆叠。
                写作不是笔记的终点，而是检验理解的方式：能用自己的话讲清楚，才算真的读懂。
            """.trimIndent(),
            annotationsText = "",
            tags = listOf("笔记法", "zettelkasten"),
            updatedAt = BASE_TIME
        ),
        SourceDocument(
            id = "src-reading-list",
            filename = "reading-list-2024.txt",
            fileType = "txt",
            pageCount = 1,
            content = "早期整理的一份待读清单，还没有被任何页面引用。",
            annotationsText = "",
            tags = listOf("归档"),
            updatedAt = BASE_TIME
        )
    )

    fun pages(): List<WikiPage> = listOf(
        page(
            path = "overview.md",
            content = """
                ---
                title: 知识库总览
                description: 个人知识管理的入口页，汇总方法、人物与对比
                date: 2025-11-20
                tags: [入口, 知识管理]
                ---

                这个知识库只有一条原则：**笔记要被引用，才会变成知识**。

                ## Key Findings

                - 先捕获再整理：收件箱是唯一的入口，分类可以推迟[^1]。
                - 永久笔记必须写成完整句子，脱离上下文也能读懂[^2]。
                - 结构服务于行动：项目结束后，相关内容应当归档而不是留在资源里[^1]。

                ```mermaid
                graph LR
                A[捕获] --> B[组织]
                B --> C[提炼]
                C --> D[表达]
                D --> A
                ```

                ## 从这里开始

                - [PARA 方法](concepts/para.md)
                - [卡片盒笔记法](concepts/zettelkasten.md)
                - [两种方法怎么选](comparisons/para-vs-zettelkasten.md)
                - [卢曼](entities/niklas-luhmann.md)

                [^1]: building-a-second-brain.pdf, p.12
                [^2]: how-to-take-smart-notes.pdf, p.7
            """.trimIndent(),
            updatedAt = BASE_TIME
        ),
        page(
            path = "concepts/para.md",
            content = """
                ---
                title: PARA 方法
                description: 按行动相关性组织信息，而不是按主题分类
                date: 2025-11-21
                tags: [方法, 组织, para]
                ---

                PARA 把信息分成四层：项目、领域、资源、归档。判断标准只有一个——**它现在和哪件正在推进的事有关**。

                | 层级 | 判断标准 | 典型内容 |
                | --- | --- | --- |
                | 项目 | 有明确终点 | 一次分享、一篇文章 |
                | 领域 | 长期维护 | 健康、财务、团队 |
                | 资源 | 未来可能用 | 剪藏、素材、书摘 |
                | 归档 | 暂时不动 | 已完成的项目 |

                写完一篇笔记后先问：它属于哪个行动？想不清就放资源，季度回顾时再处理[^1]。

                ## 常见误区

                - 用文件夹表达主题树，结果越分越碎。
                - 把「归档」当成删除，于是不敢归档。

                [^1]: building-a-second-brain.pdf, p.18
            """.trimIndent(),
            updatedAt = BASE_TIME - DAY
        ),
        page(
            path = "concepts/zettelkasten.md",
            content = """
                ---
                title: 卡片盒笔记法
                description: 用链接而非层级组织想法，让笔记自己长成网络
                date: 2025-11-21
                tags: [方法, 笔记法, zettelkasten]
                ---

                卡片盒的核心不是卡片，而是**链接**：每条永久笔记都至少连到一条已有笔记，网络由此生长。

                ## 三类笔记

                - 闪念笔记：随手记，当天处理。
                - 文献笔记：读的时候写，带上来源与页码[^1]。
                - 永久笔记：用自己的话写成完整段落，可独立阅读。

                ## 一条好笔记的形状

                1. 一句话说清这页在讲什么。
                2. 用自己的语言复述关键论证，而不是摘抄。
                3. 至少连出去一条，并说明为什么相关。

                写作时不需要从空白页开始——素材已经在网络里了[^1]。

                [^1]: how-to-take-smart-notes.pdf, p.9
            """.trimIndent(),
            updatedAt = BASE_TIME - DAY
        ),
        page(
            path = "entities/niklas-luhmann.md",
            content = """
                ---
                title: 卢曼
                description: 社会学家，卡片盒笔记法的实践者与命名来源
                date: 2025-11-22
                tags: [人物, 笔记法]
                ---

                尼克拉斯·卢曼（Niklas Luhmann）用一套纸质卡片盒写成了数十本著作与数百篇论文。

                他的做法被后人总结为[卡片盒笔记法](concepts/zettelkasten.md)：每条笔记都带编号，靠引用与分支形成网络，而不是靠主题文件夹。

                | 维度 | 卢曼的做法 | 今天的对应 |
                | --- | --- | --- |
                | 载体 | 纸质卡片 | 纯文本 / Markdown |
                | 组织 | 编号 + 分支 | 双向链接 |
                | 索引 | 关键词卡 | 标签与搜索 |
            """.trimIndent(),
            updatedAt = BASE_TIME - 2 * DAY
        ),
        page(
            path = "comparisons/para-vs-zettelkasten.md",
            content = """
                ---
                title: PARA 与卡片盒的取舍
                description: 从「组织信息」与「生长想法」两个目标比较两种方法
                date: 2025-11-22
                tags: [对比, 方法]
                ---

                两者并不互斥，但解决的问题不同。

                | 维度 | [PARA](concepts/para.md) | [卡片盒](concepts/zettelkasten.md) |
                | --- | --- | --- |
                | 主要目标 | 让信息跟着行动走 | 让想法互相连接 |
                | 结构 | 四层文件夹 | 链接网络 |
                | 适合 | 项目多、素材杂 | 长期写作、研究 |
                | 风险 | 归档后不再回看 | 网络太密难以收敛 |

                实践上常见的组合是：用 PARA 管「东西放在哪」，用卡片盒管「想法怎么长」，两者共用同一个收件箱[^1]。

                [^1]: building-a-second-brain.pdf, p.26
            """.trimIndent(),
            updatedAt = BASE_TIME - 3 * DAY
        ),
        page(
            path = "plan.md",
            content = """
                ---
                title: 四周实践计划
                description: 把方法落到每天二十分钟的最小行动
                date: 2025-11-23
                tags: [计划, 实践]
                ---

                ## 任务

                - [x] 建一个收件箱，所有输入先进这里
                - [~] 每天写一条永久笔记，用完整句子
                - [ ] 每周末做一次提炼：删掉不再需要的素材
                - [!] 归档上个季度的项目文件

                ## 每周节奏

                | 时间 | 动作 | 产出 |
                | --- | --- | --- |
                | 周一 | 清空收件箱 | 分类完成 |
                | 周三 | 写一条永久笔记 | 一条可引用笔记 |
                | 周日 | 回顾与链接 | 至少两条新连接 |

                第一周只做收件箱，不碰结构；结构是在使用中长出来的[^1]。

                [^1]: how-to-take-smart-notes.pdf, p.15
            """.trimIndent(),
            updatedAt = BASE_TIME - 4 * DAY
        )
    ).mapIndexed { index, draft -> draft.copy(topicId = TOPIC_BY_PATH[draft.path] ?: if (index == 0) null else null) }

    /** 页面与话题的初始归属，让首屏就能看到「按话题分组」的效果。 */
    private val TOPIC_BY_PATH = mapOf(
        "concepts/para.md" to "topic-method",
        "concepts/zettelkasten.md" to "topic-method",
        "comparisons/para-vs-zettelkasten.md" to "topic-method",
        "plan.md" to "topic-practice"
    )

    private fun page(path: String, content: String, updatedAt: Long): WikiPage {
        val parsed = WikiMarkdown.parse(path, content)
        val frontmatter = parsed.frontmatter
        return WikiPage(
            path = path,
            title = frontmatter?.title?.ifBlank { null } ?: WikiMarkdown.fallbackTitle(path),
            description = frontmatter?.description.orEmpty(),
            date = frontmatter?.date.orEmpty(),
            tags = frontmatter?.tags.orEmpty(),
            body = parsed.body,
            updatedAt = updatedAt,
            hasFrontmatter = frontmatter != null
        )
    }
}

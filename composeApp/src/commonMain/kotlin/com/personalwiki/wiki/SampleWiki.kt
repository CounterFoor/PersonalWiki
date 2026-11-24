package com.personalwiki.wiki

/**
 * 首次启动时灌入的示例维基：既是 UI 的演示数据，也是 lint / 搜索的验收样本。
 * 内容遵循 llmwiki 的页面规范（frontmatter、脚注引用、跨页链接、每页一个可视化）。
 */
object SampleWiki {

    private const val BASE_TIME = 1_763_000_000_000L
    private const val DAY = 86_400_000L

    fun sources(): List<SourceDocument> = listOf(
        SourceDocument(
            id = "src-kmp",
            filename = "kotlin-multiplatform.pdf",
            fileType = "pdf",
            pageCount = 42,
            content = """
                Kotlin Multiplatform 允许把业务逻辑写成一份 Kotlin 代码，编译到 JVM、Native 与 JS 等多个目标。
                它不要求共享 UI：Android 可以用 View/Compose，iOS 可以用 SwiftUI，而共享层只放 domain 与 data。
                KMP 的核心收益是 ==共享业务逻辑==，而不是共享界面；团队可以按模块逐步迁移。
                采用 KMP 之后，Android 与 iOS 的功能进度差通常从「周」收敛到「天」。
            """.trimIndent(),
            annotationsText = "共享业务逻辑是 KMP 的核心价值；UI 是否共享可以再决定",
            tags = listOf("kmp", "kotlin"),
            updatedAt = BASE_TIME
        ),
        SourceDocument(
            id = "src-cmp",
            filename = "compose-multiplatform.pdf",
            fileType = "pdf",
            pageCount = 18,
            content = """
                Compose Multiplatform 把 Jetpack Compose 的运行时与渲染带到 Desktop、iOS 与 Web。
                声明式 UI 让同一份 Composable 在不同平台上表现一致，差异集中收敛在平台入口与少量 expect/actual。
                桌面端用 Skia 直接绘制窗口，iOS 侧通过 ComposeUIViewController 嵌入 UIKit 容器。
            """.trimIndent(),
            annotationsText = "",
            tags = listOf("compose", "ui"),
            updatedAt = BASE_TIME
        ),
        SourceDocument(
            id = "src-legacy",
            filename = "legacy-notes.txt",
            fileType = "txt",
            pageCount = 1,
            content = "早期整理的一些零散摘录，还没有被任何维基页面引用。",
            annotationsText = "",
            tags = listOf("archive"),
            updatedAt = BASE_TIME
        )
    )

    fun pages(): List<WikiPage> = listOf(
        page(
            path = "overview.md",
            content = """
                ---
                title: 个人维基总览
                description: KMP 个人知识库的入口页，汇总概念、实体与对比页
                date: 2026-11-20
                tags: [overview, kmp, wiki]
                ---
                PersonalWiki 把「笔记」与「维基」放在一起：笔记是随手记录，维基是被引用、被链接、可体检的长期知识。

                ## Key Findings

                - Kotlin Multiplatform 让同一份 Compose UI 跑在 Android / iOS / Desktop / HarmonyOS[^1]
                - Compose Multiplatform 用同一套声明式 UI 覆盖四个平台[^2]

                ```mermaid
                graph LR
                    O[overview] --> K[concepts/kmp]
                    K --> C[comparisons/kmp-vs-flutter]
                    K --> J[entities/jetbrains]
                ```

                ## 从这里开始

                - [Kotlin Multiplatform](concepts/kmp.md)
                - [Compose Multiplatform](concepts/compose-multiplatform.md)
                - [JetBrains](entities/jetbrains.md)
                - [KMP 与 Flutter 对比](comparisons/kmp-vs-flutter.md)

                [^1]: kotlin-multiplatform.pdf, p.3
                [^2]: compose-multiplatform.pdf, p.7
            """.trimIndent()
        ),
        page(
            path = "concepts/kmp.md",
            content = """
                ---
                title: Kotlin Multiplatform
                description: 用一份 Kotlin 代码覆盖多平台，共享业务逻辑而不强制共享 UI
                date: 2026-11-21
                tags: [kmp, architecture]
                ---
                Kotlin Multiplatform（KMP）把 domain 与 data 层编译成各平台原生产物，界面仍可各写各的[^1]。

                | 共享范围 | 推荐做法 | 代价 |
                | --- | --- | --- |
                | domain / data | 放 commonMain | 需要避免 JVM 专属 API |
                | UI | 可选 Compose Multiplatform | 平台控件差异需额外打磨 |
                | 平台能力 | expect/actual 收口 | 每加一个平台补一份 actual |

                相关：[JetBrains](entities/jetbrains.md)、[KMP 与 Flutter 对比](comparisons/kmp-vs-flutter.md)

                [^1]: kotlin-multiplatform.pdf, p.3
            """.trimIndent()
        ),
        page(
            path = "concepts/compose-multiplatform.md",
            content = """
                ---
                title: Compose Multiplatform
                description: 声明式 UI 的跨平台实现，一套 Composable 覆盖 Android、iOS、Desktop 与 HarmonyOS
                date: 2026-11-21
                tags: [compose, ui]
                ---
                Compose Multiplatform 让 UI 代码也进入共享层，平台入口只保留 Activity / UIViewController / Window[^1]。

                ```mermaid
                graph TD
                    UI[commonMain UI] --> A[Android]
                    UI --> I[iOS]
                    UI --> D[Desktop]
                    UI --> H[HarmonyOS]
                ```

                依赖 [Kotlin Multiplatform](kmp.md) 的编译产物。

                [^1]: compose-multiplatform.pdf, p.7
            """.trimIndent()
        ),
        page(
            path = "entities/jetbrains.md",
            content = """
                ---
                title: JetBrains
                description: Kotlin 与 Compose Multiplatform 的维护方，也是 KMP 工具链的主要推动者
                date: 2026-11-22
                tags: [entity, tooling]
                ---
                JetBrains 维护 Kotlin 编译器、IntelliJ 平台与 Compose Multiplatform[^1]。

                | 项目 | 角色 |
                | --- | --- |
                | Kotlin | 语言与编译器 |
                | Compose Multiplatform | 跨平台 UI |
                | Fleet / IntelliJ | 开发工具 |

                相关概念：[Kotlin Multiplatform](../concepts/kmp.md)

                [^1]: kotlin-multiplatform.pdf, p.1
            """.trimIndent()
        ),
        page(
            path = "comparisons/kmp-vs-flutter.md",
            content = """
                ---
                title: KMP 与 Flutter 对比
                description: 从共享范围、平台控件与生态成熟度三个维度比较两种跨平台方案
                date: 2026-11-23
                tags: [comparison, kmp, flutter]
                ---
                两者都能跨平台，但 KMP 共享的是业务逻辑，Flutter 共享的是渲染层[^1][^2]。

                | 维度 | KMP | Flutter |
                | --- | --- | --- |
                | 共享范围 | domain + data（UI 可选） | 整个 UI |
                | 平台控件 | 原生控件为主 | 自绘控件 |
                | 生态 | 复用 JVM / Native 生态 | 依赖 Dart 生态 |

                相关概念：[Kotlin Multiplatform](../concepts/kmp.md)

                [^1]: kotlin-multiplatform.pdf, p.5
                [^2]: compose-multiplatform.pdf, p.9
            """.trimIndent()
        ),
        page(
            path = "plan.md",
            content = """
                ---
                title: 迁移计划
                description: 把现有笔记应用逐步演进为知识库的阶段性任务
                date: 2026-11-24
                tags: [plan, roadmap]
                ---
                按阶段推进，完成一项就把状态改掉。

                ## 阶段一：基础设施

                - [x] 搭好 KMP 骨架与三端构建
                - [x] 用 SQLDelight 替换内存仓库
                - [~] 移植 llmwiki 的引用图与体检

                ## 阶段二：知识化

                - [ ] 接入 Markdown 渲染
                - [!] 云端同步 — 阻塞：需要账号体系

                ```mermaid
                graph LR
                    P1[阶段一] --> P2[阶段二]
                ```

                回到 [总览](overview.md)。
            """.trimIndent()
        )
    ).map { it.copy(updatedAt = BASE_TIME + DAY) }

    /** 用 markdown 原文构造页面，确保示例数据走的是与真实写入同一条解析路径。 */
    private fun page(path: String, content: String): WikiPage {
        val parsed = WikiMarkdown.parse(path, content)
        val frontmatter = parsed.frontmatter
        return WikiPage(
            path = path,
            title = frontmatter?.title?.ifBlank { null } ?: WikiMarkdown.fallbackTitle(path),
            description = frontmatter?.description.orEmpty(),
            date = frontmatter?.date.orEmpty(),
            tags = frontmatter?.tags.orEmpty(),
            body = parsed.body,
            updatedAt = BASE_TIME,
            hasFrontmatter = frontmatter != null
        )
    }
}

package com.personalwiki.ui.wiki

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.personalwiki.wiki.ReferenceType
import com.personalwiki.wiki.SourceKind
import com.personalwiki.wiki.WikiMarkdown
import com.personalwiki.wiki.WikiRepository

/**
 * 维基页阅读视图：正文 + 脚注引用 + 相关页面 + 反链。
 *
 * 「反链」与「引用」都直接读引用图，因此编辑正文后无需额外维护索引。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WikiPageScreen(
    repository: WikiRepository,
    path: String,
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit
) {
    val pages by repository.observePages().collectAsState()
    val graph by repository.observeGraph().collectAsState()
    val page = pages.firstOrNull { it.path == path }
    val parsed = remember(page) { page?.let { WikiMarkdown.parse(it.path, it.body) } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(page?.title ?: "页面", maxLines = 1) },
                navigationIcon = { TextButton(onClick = onBack) { Text("返回") } }
            )
        }
    ) { innerPadding ->
        if (page == null) {
            Text(
                text = "找不到页面「$path」",
                modifier = Modifier.padding(innerPadding).padding(16.dp)
            )
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(page.kind.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text(page.date, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(page.path, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (page.description.isNotBlank()) {
                Text(
                    text = page.description,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (page.tags.isNotEmpty()) {
                Text(
                    text = page.tags.joinToString(" ") { "#$it" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            MarkdownBody(body = page.body, modifier = Modifier.fillMaxWidth())

            val citations = parsed?.citations.orEmpty()
            if (citations.isNotEmpty()) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                SectionTitle("引用来源")
                citations.forEach { citation ->
                    Text(
                        text = "[${citation.marker}] ${citation.filename}" +
                            (citation.page?.let { " · p.$it" } ?: "") +
                            (citation.note?.let { " · $it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            val links = parsed?.links.orEmpty()
            if (links.isNotEmpty()) {
                SectionTitle("相关页面")
                links.forEach { link ->
                    val target = pages.firstOrNull {
                        it.path == link || it.path == "$link.md" || it.path.removeSuffix(".md") == link
                    }
                    LinkRow(
                        title = target?.title ?: link,
                        subtitle = target?.description.orEmpty().ifBlank { link },
                        onClick = target?.let { { onOpenPage(it.path) } }
                    )
                }
            }

            val backlinks = graph.backlinks(page.path).mapNotNull { edge -> graph.node(edge.sourceId) }
            if (backlinks.isNotEmpty()) {
                SectionTitle("被引用")
                backlinks.distinctBy { it.id }.forEach { node ->
                    LinkRow(
                        title = node.title,
                        subtitle = if (node.sourceKind == SourceKind.Wiki) node.path else "源文件",
                        onClick = if (node.sourceKind == SourceKind.Wiki) {
                            { onOpenPage(node.path) }
                        } else {
                            null
                        }
                    )
                }
            }

            val citingSources = graph.forwardLinks(page.path).filter { it.type == ReferenceType.Citation }
            if (citingSources.isNotEmpty()) {
                SectionTitle("本页引用的源")
                citingSources.forEach { edge ->
                    Text(
                        text = "${edge.targetId.removePrefix("src:")} · 第 ${edge.page ?: 1} 页",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            Text(
                text = " ",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 24.dp)
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 10.dp)
    )
}

@Composable
private fun LinkRow(title: String, subtitle: String, onClick: (() -> Unit)?) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}


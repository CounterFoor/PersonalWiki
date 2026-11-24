package com.personalwiki.ui.wiki

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.personalwiki.wiki.LintFinding
import com.personalwiki.wiki.LintSeverity
import com.personalwiki.wiki.WikiLint
import com.personalwiki.wiki.WikiRepository

/**
 * 体检报告：先看 error（必须修），再看 warn（维护债）。
 * 对应 llmwiki 的 `lint` 工具，语义审查（矛盾/缺页）留给后续 LLM 接入。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WikiLintScreen(
    repository: WikiRepository,
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit
) {
    val pages by repository.observePages().collectAsState()
    val graph by repository.observeGraph().collectAsState()
    val findings = remember(pages, graph) { repository.lint() }
    val errors = WikiLint.errors(findings)
    val warnings = WikiLint.warnings(findings)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("体检") },
                navigationIcon = { TextButton(onClick = onBack) { Text("返回") } }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (errors.isEmpty()) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        }
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (errors.isEmpty() && warnings.isEmpty()) "全部通过" else "${errors.size} 个错误 · ${warnings.size} 个提醒",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "检查项：frontmatter、可视化、脚注解析、跨页链接、孤页、未引用源、过期页",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            if (errors.isNotEmpty()) {
                item { SectionHeader("错误（必须修）", MaterialTheme.colorScheme.error) }
                items(errors) { finding -> FindingCard(finding, onOpenPage) }
            }
            if (warnings.isNotEmpty()) {
                item { SectionHeader("提醒（维护债）", MaterialTheme.colorScheme.onSurfaceVariant) }
                items(warnings) { finding -> FindingCard(finding, onOpenPage) }
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String, color: Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = color,
        modifier = Modifier.padding(top = 8.dp)
    )
}

@Composable
private fun FindingCard(finding: LintFinding, onOpenPage: (String) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (finding.severity == LintSeverity.Error) "ERROR" else "WARN",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (finding.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(finding.code, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            Text(finding.message, style = MaterialTheme.typography.bodyMedium)
            if (finding.path.isNotBlank()) {
                TextButton(onClick = { onOpenPage(finding.path) }) {
                    Text(finding.path, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

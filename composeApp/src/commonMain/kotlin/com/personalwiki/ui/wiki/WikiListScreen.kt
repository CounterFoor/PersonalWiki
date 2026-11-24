package com.personalwiki.ui.wiki

import androidx.compose.foundation.clickable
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.personalwiki.navigation.Screen
import com.personalwiki.ui.components.AppBottomBar
import com.personalwiki.wiki.LintFinding
import com.personalwiki.wiki.PageKind
import com.personalwiki.wiki.SearchHit
import com.personalwiki.wiki.WikiPage
import com.personalwiki.wiki.WikiRepository

/**
 * 百科首页：总览卡 + 按类别分组的页面列表 + 全库搜索。
 * 搜索同时覆盖 wiki 页与源文件，命中结果带匹配类型标签（对应 llmwiki 的 search 工具）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WikiListScreen(
    repository: WikiRepository,
    onOpenPage: (String) -> Unit,
    onOpenGraph: () -> Unit,
    onOpenLint: () -> Unit,
    onSelectTab: (Screen) -> Unit
) {
    val pages by repository.observePages().collectAsState()
    val graph by repository.observeGraph().collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var findings by remember { mutableStateOf<List<LintFinding>>(emptyList()) }
    var showDiagnostics by rememberSaveable { mutableStateOf(false) }

    val hits = remember(query, pages, graph) {
        if (query.isBlank()) emptyList() else repository.search(query)
    }
    val overview = pages.firstOrNull { it.kind == PageKind.Overview }
    val errorCount = remember(showDiagnostics) { if (showDiagnostics) repository.lint().count { it.isError } else 0 }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("百科") },
                actions = {
                    TextButton(onClick = onOpenGraph) { Text("图谱") }
                    TextButton(onClick = {
                        findings = repository.lint()
                        showDiagnostics = true
                        onOpenLint()
                    }) {
                        Text(if (showDiagnostics && errorCount > 0) "体检 $errorCount" else "体检")
                    }
                }
            )
        },
        bottomBar = { AppBottomBar(selected = Screen.Wiki, onSelect = onSelectTab) }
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
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("搜索页面、源文件与批注") },
                    singleLine = true
                )
            }

            if (query.isNotBlank()) {
                if (hits.isEmpty()) {
                    item {
                        Text(
                            text = "没有匹配「$query」的内容",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    }
                }
                items(hits, key = { it.id }) { hit -> SearchHitCard(hit, onOpenPage) }
                return@LazyColumn
            }

            overview?.let { page ->
                item { HubCard(page, onOpenPage) }
            }

            val sections = listOf(
                PageKind.Concept to "概念",
                PageKind.Entity to "实体",
                PageKind.Comparison to "对比",
                PageKind.Plan to "计划",
                PageKind.Other to "其他"
            )
            for ((kind, label) in sections) {
                val group = pages.filter { it.kind == kind }
                if (group.isEmpty()) continue
                item(key = "header-$label") {
                    Text(
                        text = "$label（${group.size}）",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
                items(group, key = { it.path }) { page -> PageCard(page, onOpenPage) }
            }

            item(key = "sources") {
                Text(
                    text = "源文件（${graph.nodes.count { it.sourceKind == com.personalwiki.wiki.SourceKind.Source }}）",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 14.dp)
                )
            }
        }
    }
}

@Composable
private fun HubCard(page: WikiPage, onOpenPage: (String) -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenPage(page.path) },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("总览", style = MaterialTheme.typography.labelMedium)
            Text(page.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            if (page.description.isNotBlank()) {
                Text(page.description, style = MaterialTheme.typography.bodyMedium)
            }
            Text(
                text = "点击进入枢纽页 · 引用与反链自动维护",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PageCard(page: WikiPage, onOpenPage: (String) -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenPage(page.path) }
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(page.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
            if (page.description.isNotBlank()) {
                Text(
                    text = page.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(page.date, style = MaterialTheme.typography.labelSmall)
                Text(page.path, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun SearchHitCard(hit: SearchHit, onOpenPage: (String) -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenPage(hit.path) }
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(hit.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                Text(
                    text = if (hit.kind == com.personalwiki.wiki.SourceKind.Wiki) "页面" else "源文件",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(hit.snippet, style = MaterialTheme.typography.bodySmall)
            Text(
                text = hit.matchKind.label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

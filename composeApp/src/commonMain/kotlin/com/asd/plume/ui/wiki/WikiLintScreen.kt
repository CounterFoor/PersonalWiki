package com.asd.plume.ui.wiki

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.asd.plume.ui.components.AppBadge
import com.asd.plume.ui.components.AppCard
import com.asd.plume.ui.components.AppIcon
import com.asd.plume.ui.components.AppIconKind
import com.asd.plume.ui.components.EmptyState
import com.asd.plume.ui.components.HeroHeader
import com.asd.plume.ui.components.IconAction
import com.asd.plume.ui.components.SectionHeader
import com.asd.plume.i18n.I18n
import com.asd.plume.ui.theme.LocalPlumePalette
import com.asd.plume.ui.theme.Radius
import com.asd.plume.ui.theme.Spacing
import com.asd.plume.wiki.LintFinding
import com.asd.plume.wiki.LintSeverity
import com.asd.plume.wiki.WikiLint
import com.asd.plume.wiki.WikiRepository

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
    val scheme = MaterialTheme.colorScheme

    Scaffold(
        containerColor = scheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = scheme.background),
                title = { Text(I18n.t("体检", "Lint"), style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = { IconAction(kind = AppIconKind.Back, onClick = onBack) }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = Spacing.screenHorizontal,
                end = Spacing.screenHorizontal,
                top = Spacing.sm,
                bottom = Spacing.xxl
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            item {
                HeroHeader(
                    title = if (errors.isEmpty()) I18n.t("结构健康", "Structure is healthy") else I18n.t("需要修复", "Needs fixing"),
                    subtitle = I18n.t("检查项：frontmatter、可视化、脚注解析、跨页链接、孤页、未引用源、过期页", "Checks: frontmatter, visuals, footnote parsing, cross-page links, orphans, uncited sources, stale pages"),
                    stats = listOf(
                        errors.size.toString() to I18n.t("错误", "Errors"),
                        warnings.size.toString() to I18n.t("提醒", "Warnings")
                    )
                )
            }

            if (errors.isEmpty() && warnings.isEmpty()) {
                item {
                    EmptyState(
                        icon = AppIconKind.Lint,
                        title = I18n.t("全部通过", "All checks passed"),
                        message = I18n.t("页面结构、引用与可视化都符合规范", "Page structure, citations and visuals meet the guidelines")
                    )
                }
            }

            if (errors.isNotEmpty()) {
                item { SectionHeader(title = I18n.t("错误 · 必须修", "Errors · must fix"), count = errors.size) }
                items(errors, key = { it.code + it.path }) { finding ->
                    FindingCard(finding, onOpenPage)
                }
            }
            if (warnings.isNotEmpty()) {
                item { SectionHeader(title = I18n.t("提醒 · 维护债", "Warnings · maintenance debt"), count = warnings.size) }
                items(warnings, key = { it.code + it.path }) { finding ->
                    FindingCard(finding, onOpenPage)
                }
            }
        }
    }
}

@Composable
private fun FindingCard(finding: LintFinding, onOpenPage: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val palette = LocalPlumePalette.current
    val isError = finding.severity == LintSeverity.Error
    // 提醒用琥珀（状态色，不是品牌色）：它必须与错误红一眼分开，又不混进品牌蓝里。
    val accent = if (isError) scheme.error else palette.warn
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(androidx.compose.foundation.layout.IntrinsicSize.Min)
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(accent.copy(alpha = 0.75f))
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(lerp(accent, scheme.surface, 0.82f)),
                        contentAlignment = Alignment.Center
                    ) {
                        AppIcon(
                            kind = if (isError) AppIconKind.Close else AppIconKind.Lint,
                            size = 12.dp,
                            tint = accent
                        )
                    }
                    AppBadge(
                        text = if (isError) "ERROR" else "WARN",
                        container = lerp(accent, scheme.surface, 0.84f),
                        content = accent
                    )
                    Text(
                        text = finding.code,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = finding.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurface
                )
                if (finding.path.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onOpenPage(finding.path) }
                            .padding(horizontal = Spacing.xs, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        AppIcon(
                            kind = AppIconKind.Source,
                            size = 12.dp,
                            tint = scheme.primary
                        )
                        Text(
                            text = finding.path,
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

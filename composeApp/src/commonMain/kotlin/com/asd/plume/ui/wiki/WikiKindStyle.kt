package com.asd.plume.ui.wiki

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.asd.plume.wiki.PageKind

/**
 * 页面类型的徽章配色。
 *
 * 六个类型全部落在品牌蓝家族里，靠「靛蓝 / 长春花 / 天蓝 / 中性」四档区分，
 * 不再引入图标之外的色相。手机卡片、详情头卡与桌面列表行共用这一份映射，
 * 避免两端各改各的。
 */
@Composable
internal fun pageKindContainer(kind: PageKind): Color {
    val scheme = MaterialTheme.colorScheme
    return when (kind) {
        PageKind.Overview, PageKind.Comparison -> scheme.primaryContainer
        PageKind.Concept -> scheme.secondaryContainer
        PageKind.Plan, PageKind.Entity -> scheme.tertiaryContainer
        PageKind.Other -> scheme.surfaceContainerHighest
    }
}

@Composable
internal fun pageKindContent(kind: PageKind): Color {
    val scheme = MaterialTheme.colorScheme
    return when (kind) {
        PageKind.Overview, PageKind.Comparison -> scheme.onPrimaryContainer
        PageKind.Concept -> scheme.onSecondaryContainer
        PageKind.Plan, PageKind.Entity -> scheme.onTertiaryContainer
        PageKind.Other -> scheme.onSurfaceVariant
    }
}

package com.personalwiki.ui.theme

import androidx.compose.ui.unit.dp

/**
 * 间距与尺寸令牌。
 *
 * 这里只放「跨屏幕复用的常量」，避免每个屏幕各写一套 padding 数字：
 * 屏幕内的 1~2dp 微调仍可直接写字面量。
 */
object Spacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp

    /** 列表底部留白：给 FAB 与底部导航让位。 */
    val listBottom = 112.dp

    /** 屏幕左右边距。 */
    val screenHorizontal = 16.dp
}

object Radius {
    val sm = 10.dp
    val md = 14.dp
    val card = 18.dp
    val hero = 26.dp
}

object IconSize {
    val sm = 16.dp
    val md = 20.dp
    val lg = 24.dp
    val hero = 40.dp
}

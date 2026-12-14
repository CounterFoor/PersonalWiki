package com.asd.plume.ui.theme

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
    val xs = 8.dp
    val sm = 10.dp
    val md = 14.dp
    val card = 18.dp
    val hero = 26.dp
}

/**
 * 描边宽度令牌。
 *
 * 界面层级靠「面 + 细线」而不是阴影：浅色底已经是浅蓝，再叠阴影会显脏。
 */
object Border {
    /** 卡片、输入框的描边。 */
    val hairline = 1.dp

    /** 分区标题左侧的短竖条、列表选中指示条。 */
    val accent = 3.dp
}

object IconSize {
    val sm = 16.dp
    val md = 20.dp
    val lg = 24.dp
    val hero = 40.dp
}

/**
 * 桌面工作区的尺寸令牌。
 *
 * 桌面与手机共用 [Spacing]/[Radius]，但三栏布局另有节奏：所有栏头同高、
 * 列表行同高、正文有阅读最大宽度。把这些数字集中在这里，三栏才不会各写一套。
 */
object DesktopMetrics {
    /** 每一栏的头部高度：侧栏、列表、详情、信息栏共用，横向看过去是一条线。 */
    val headerHeight = 56.dp
    val tabStripHeight = 38.dp

    /** 侧栏/信息栏内部的左右内距。 */
    val railPadding = 12.dp

    /** 列表行高（单行标题时的一致性锚点）。 */
    val rowHeight = 34.dp

    /** 正文阅读列的最大宽度：超过这个宽度行长得难读。 */
    val readingMaxWidth = 720.dp

    /** 正文阅读列的左右留白。 */
    val readingPadding = 44.dp

    /** 工具条上的小按钮边长。 */
    val iconButton = 28.dp

    /** 纸面卡片离窗口边缘的留白（画布露出的一圈）。 */
    val sheetInset = 10.dp

    /** 分栏手柄的命中宽度，也是两张纸面之间的留缝。 */
    val handleWidth = 9.dp
}

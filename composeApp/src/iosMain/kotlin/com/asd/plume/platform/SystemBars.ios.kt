package com.asd.plume.platform

import androidx.compose.runtime.Composable

/** iOS：系统栏由 UIKit 管理，Compose 只负责内容区，无需额外处理。 */
@Composable
actual fun SystemBarsEffect(darkTheme: Boolean) = Unit

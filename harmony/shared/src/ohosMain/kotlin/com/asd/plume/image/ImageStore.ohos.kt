package com.asd.plume.image

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/**
 * 鸿蒙端暂未接入图片导入（需要走 HarmonyOS 的 PhotoAccessHelper / DocumentViewPicker）。
 * 接口保持同一份，UI 给「暂不支持」的诚实提示；已写入的 image:// 引用会显示占位说明。
 */
@Composable
actual fun rememberImageStore(): ImageStore = remember { UnsupportedImageStore }

@Composable
actual fun rememberImagePicker(onResult: (ImagePickResult) -> Unit): ImagePickerLauncher {
    val latest = rememberUpdatedState(onResult)
    return remember {
        ImagePickerLauncher(isSupported = false) {
            latest.value(ImagePickResult.Unsupported("鸿蒙端暂不支持插入图片，可先在桌面端添加"))
        }
    }
}

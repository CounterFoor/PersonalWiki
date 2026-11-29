package com.asd.plume.image

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/**
 * iOS 端暂未接入图片导入：接口保持同一份，UI 给「暂不支持」的诚实提示，
 * 而不是假装插入成功。后续可用 PHPickerViewController / NSDocumentPicker 实现。
 */
@Composable
actual fun rememberImageStore(): ImageStore = remember { UnsupportedImageStore }

@Composable
actual fun rememberImagePicker(onResult: (ImagePickResult) -> Unit): ImagePickerLauncher {
    val latest = rememberUpdatedState(onResult)
    return remember {
        ImagePickerLauncher(isSupported = false) {
            latest.value(ImagePickResult.Unsupported("iOS 端暂不支持插入图片，可先在桌面端添加"))
        }
    }
}

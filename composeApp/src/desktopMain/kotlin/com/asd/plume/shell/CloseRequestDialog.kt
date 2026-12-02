package com.asd.plume.shell

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * 关闭询问对话框（design D6/D7）。
 *
 * 用应用内 Material3 AlertDialog 而不是 AWT Dialog：与窗口同一套主题、同一套输入法/DPI 处理；
 * 对话框打开期间 `onCloseRequest` 已被拒绝关闭，窗口保持可见（D7）。
 * 只有勾选「记住我的选择」才把行为写进偏好；默认复选框不勾，避免误记。
 */
@Composable
fun CloseRequestDialog(
    visible: Boolean,
    rememberChoice: Boolean,
    onRememberChange: (Boolean) -> Unit,
    onMinimize: () -> Unit,
    onQuit: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("关闭羽记") },
        text = {
            Column {
                Text("最小化到系统托盘，还是完全退出？")
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = rememberChoice, onCheckedChange = onRememberChange)
                    Spacer(Modifier.width(4.dp))
                    Text("记住我的选择")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onMinimize) { Text("最小化到托盘") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDismiss) { Text("取消") }
                TextButton(onClick = onQuit) { Text("退出") }
            }
        }
    )
}

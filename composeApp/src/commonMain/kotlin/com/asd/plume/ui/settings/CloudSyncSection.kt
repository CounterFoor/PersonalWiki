package com.asd.plume.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.asd.plume.cloud.CloudSyncResult
import com.asd.plume.cloud.CloudSyncService
import com.asd.plume.cloud.CloudSyncState
import com.asd.plume.i18n.I18n
import com.asd.plume.platform.nowMillis
import com.asd.plume.ui.components.InfoRow
import com.asd.plume.ui.theme.Spacing
import com.asd.plume.util.relativeTimeLabel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** 未登录时服务器地址输入框的默认值：本机自建服务器。 */
private const val DEFAULT_SERVER_URL = "http://127.0.0.1:8787"

/**
 * 云同步面板：移动端设置页与桌面设置页共用。
 *
 * 只观察 [CloudSyncService.state] 与 [CloudSyncService.busy]，所有操作通过
 * [CloudSyncService] 的挂起函数完成，不直接碰网络或平台存储。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudSyncPanel(
    cloud: CloudSyncService,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val state by cloud.state.collectAsState()
    val busy by cloud.busy.collectAsState()
    val scope = rememberCoroutineScope()

    var serverUrl by remember { mutableStateOf(DEFAULT_SERVER_URL) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var resultOk by remember { mutableStateOf(true) }
    var resultText by remember { mutableStateOf<String?>(null) }

    // 退出登录或失败后如果状态里还记着服务器地址，回填输入框，避免重复输入。
    val rememberedServer = when (val s = state) {
        is CloudSyncState.SignedOut -> s.serverUrl
        is CloudSyncState.Failed -> s.serverUrl
        else -> ""
    }
    LaunchedEffect(rememberedServer) {
        if (rememberedServer.isNotBlank()) serverUrl = rememberedServer
    }

    fun runBlock(block: suspend () -> CloudSyncResult, onSuccess: () -> Unit = {}) {
        if (busy) return
        scope.launch {
            val result = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                CloudSyncResult(ok = false, message = e.message.orEmpty())
            }
            resultOk = result.ok
            resultText = describeResult(result)
            if (result.ok) onSuccess()
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.md)
    ) {
        when (val current = state) {
            is CloudSyncState.Disabled -> {
                Text(
                    text = I18n.t("云端同步未启用", "Cloud sync is disabled"),
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onSurface
                )
                Text(
                    text = I18n.t(
                        "当前平台还没有接入云端传输；本地的笔记、百科与主题照常使用。",
                        "Cloud transport is not connected on this platform yet. Local notes, wiki and topics keep working as usual."
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
            }

            is CloudSyncState.SignedOut -> {
                Text(
                    text = I18n.t(
                        "本地优先：离线也能正常使用，登录后才会与你自己的服务器双向同步。",
                        "Local-first: everything works offline; signing in enables two-way sync with your own server."
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(I18n.t("服务器地址", "Server URL")) },
                    singleLine = true,
                    enabled = !busy
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(I18n.t("用户名", "Username")) },
                    singleLine = true,
                    enabled = !busy
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(I18n.t("密码", "Password")) },
                    singleLine = true,
                    enabled = !busy,
                    visualTransformation = PasswordVisualTransformation()
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    CloudPillButton(
                        label = I18n.t("登录", "Sign in"),
                        enabled = !busy,
                        onClick = {
                            runBlock({ cloud.login(serverUrl, username, password) }) { password = "" }
                        }
                    )
                    CloudPillButton(
                        label = I18n.t("注册并登录", "Register & sign in"),
                        enabled = !busy,
                        primary = false,
                        onClick = {
                            runBlock({ cloud.register(serverUrl, username, password) }) { password = "" }
                        }
                    )
                }
                if (busy) {
                    Text(
                        text = I18n.t("正在登录…", "Signing in…"),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                }
                resultText?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (resultOk) scheme.onSurfaceVariant else scheme.error
                    )
                }
            }

            is CloudSyncState.Syncing -> {
                Text(
                    text = I18n.t("正在同步…", "Syncing…"),
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onSurface
                )
                InfoRow(label = I18n.t("账号", "Account"), value = current.username)
                InfoRow(label = I18n.t("服务器", "Server"), value = current.serverUrl)
            }

            is CloudSyncState.Synced -> {
                Text(
                    text = I18n.t("已登录：${current.username}", "Signed in as ${current.username}"),
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onSurface
                )
                InfoRow(label = I18n.t("服务器", "Server"), value = current.serverUrl)
                InfoRow(
                    label = I18n.t("上次同步", "Last sync"),
                    value = if (current.lastSyncAt > 0) {
                        relativeTimeLabel(nowMillis(), current.lastSyncAt)
                    } else {
                        I18n.t("尚未同步", "Not synced yet")
                    }
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    CloudPillButton(
                        label = I18n.t("立即同步", "Sync now"),
                        enabled = !busy,
                        onClick = { runBlock({ cloud.syncNow() }) }
                    )
                    CloudPillButton(
                        label = I18n.t("退出登录", "Sign out"),
                        enabled = !busy,
                        primary = false,
                        onClick = { runBlock({ cloud.logout() }) { resultText = null } }
                    )
                }
                if (busy) {
                    Text(
                        text = I18n.t("正在同步…", "Syncing…"),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                }
                resultText?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (resultOk) scheme.onSurfaceVariant else scheme.error
                    )
                }
            }

            is CloudSyncState.Failed -> {
                current.username?.takeIf { it.isNotBlank() }?.let {
                    InfoRow(label = I18n.t("账号", "Account"), value = it)
                }
                if (current.serverUrl.isNotBlank()) {
                    InfoRow(label = I18n.t("服务器", "Server"), value = current.serverUrl)
                }
                Text(
                    text = current.message.ifBlank { I18n.t("同步失败", "Sync failed") },
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.error
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    CloudPillButton(
                        label = I18n.t("重试", "Retry"),
                        enabled = !busy,
                        onClick = { runBlock({ cloud.syncNow() }) }
                    )
                    CloudPillButton(
                        label = I18n.t("退出登录", "Sign out"),
                        enabled = !busy,
                        primary = false,
                        onClick = { runBlock({ cloud.logout() }) { resultText = null } }
                    )
                }
                if (busy) {
                    Text(
                        text = I18n.t("正在同步…", "Syncing…"),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                }
                resultText?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (resultOk) scheme.onSurfaceVariant else scheme.error
                    )
                }
            }
        }
    }
}

/** 把 [CloudSyncResult] 变成一行给用户看的结果文字；冲突数单独说明。 */
private fun describeResult(result: CloudSyncResult): String {
    val parts = mutableListOf<String>()
    if (result.message.isNotBlank()) parts += result.message
    if (result.ok && (result.pushed > 0 || result.pulled > 0)) {
        parts += "↑${result.pushed} ↓${result.pulled}"
    }
    if (result.conflicts > 0) {
        parts += I18n.t(
            "${result.conflicts} 条冲突已采用云端版本",
            "${result.conflicts} conflict(s) resolved to cloud version"
        )
    }
    if (parts.isEmpty()) {
        parts += if (result.ok) I18n.t("同步完成", "Sync complete") else I18n.t("操作失败", "Operation failed")
    }
    return parts.joinToString(" · ")
}

/** 与设置页账号行一致的胶囊按钮（Material3 Surface(onClick)）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CloudPillButton(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    primary: Boolean = true
) {
    val scheme = MaterialTheme.colorScheme
    val background = when {
        primary && enabled -> scheme.primary
        primary -> scheme.primary.copy(alpha = 0.4f)
        enabled -> scheme.surfaceContainerHigh
        else -> scheme.surfaceContainerHigh.copy(alpha = 0.5f)
    }
    val foreground = when {
        primary && enabled -> scheme.onPrimary
        primary -> scheme.onPrimary.copy(alpha = 0.7f)
        enabled -> scheme.onSurface
        else -> scheme.onSurface.copy(alpha = 0.45f)
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(50),
        color = background,
        contentColor = foreground
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
}

package com.asd.plume.platform

import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

/**
 * 桌面端「分享」：把标题 + 正文放进系统剪贴板。
 *
 * Windows 用户分享一段文字的常规路径就是复制（微信 / 邮件 / 文档都能粘），
 * 比弹一个只能「另存为」的对话框更顺手；也避免引入平台相关的分享 SDK。
 */
class DesktopShareService : ShareService {

    override fun share(title: String, text: String) {
        val payload = if (title.isBlank()) text else "$title\n\n$text"
        runCatching {
            val clipboard = Toolkit.getDefaultToolkit().systemClipboard
            clipboard.setContents(StringSelection(payload), null)
        }
    }
}

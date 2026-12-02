package com.asd.plume.navigation

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/**
 * 从 `.md` 文件导入的**未保存草稿**（设计 D19）。
 *
 * 羽记的笔记存在 SQLite 里，没有「文件即文档」的概念；双击 `.md` 只是把它读成一份草稿，
 * 用户点保存之后才成为普通笔记，原文件永远不回写。
 *
 * @param title 标题，通常是文件名去掉扩展名
 * @param body 文件正文（已按 UTF-8 → 系统默认字符集两级回退解码）
 * @param sourcePath 来源文件的绝对路径；只在状态栏展示「来自 a.md」，不参与落库
 */
data class NoteDraft(
    val title: String,
    val body: String,
    val sourcePath: String? = null,
)

/**
 * 桌面外壳 → Compose 的草稿投递通道。
 *
 * 为什么不用 [AppCommand]：命令流 `AppCommands` 没有 replay，窗口隐藏到托盘再显示、
 * 或外壳在首帧把草稿交过来时，收集器可能还没注册，事件就永久丢了。这里用
 * `replay = 1` 兜住「先投递、后收集」的时序，收集方处理完再 [consume] 清掉缓存，
 * 避免窗口重建时又打开同一份草稿。
 *
 * 移动端/鸿蒙不会调用 [deliver]，效果等同于不存在。
 */
object DraftRequests {
    private val _requests = MutableSharedFlow<List<NoteDraft>>(
        replay = 1,
        extraBufferCapacity = 15,
    )

    /** 待打开的草稿（一次可能有多份：命令行给多个路径、或拖入多个文件）。 */
    val requests: SharedFlow<List<NoteDraft>> = _requests

    /** 由桌面外壳调用：把已导入的草稿交给界面。空列表视为无操作。 */
    fun deliver(drafts: List<NoteDraft>) {
        if (drafts.isNotEmpty()) _requests.tryEmit(drafts)
    }

    /** 由界面调用：确认已消费，清空 replay 缓存。 */
    fun consume() {
        _requests.resetReplayCache()
    }
}

/**
 * 桌面外壳 → 界面的一次性提示（打开失败、关联结果等）。
 *
 * 与 [DraftRequests] 同样的 replay 语义；界面用底部横幅展示几秒后自动消失，
 * 不弹系统对话框（设计 D3/D19 的「一次性提示」）。
 */
object Notices {
    private val _messages = MutableSharedFlow<String>(replay = 1, extraBufferCapacity = 7)

    val messages: SharedFlow<String> = _messages

    fun show(text: String) {
        if (text.isNotBlank()) _messages.tryEmit(text)
    }

    fun consume() {
        _messages.resetReplayCache()
    }
}

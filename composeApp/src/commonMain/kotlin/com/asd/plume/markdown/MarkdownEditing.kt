package com.asd.plume.markdown

/** 一次文本编辑的结果：新正文 + 建议的光标位置。 */
data class MarkdownTextEdit(val text: String, val cursor: Int)

/**
 * 编辑区的文本操作。抽成纯函数是为了能单测：
 * 插入图片时要保证引用独占一行，否则图片块解析不出来。
 */
object MarkdownEditing {

    /**
     * 在 [selectionStart]..[selectionEnd] 处插入一段独占一行的 markdown（通常是图片引用），
     * 必要时自动补空行，并把光标停在插入内容末尾。
     */
    fun insertBlock(text: String, selectionStart: Int, selectionEnd: Int, snippet: String): MarkdownTextEdit {
        require(snippet.isNotBlank()) { "插入内容不能为空" }
        val start = selectionStart.coerceIn(0, text.length)
        val end = selectionEnd.coerceIn(start, text.length)
        val before = text.substring(0, start)
        val after = text.substring(end)

        val prefix = when {
            before.isEmpty() -> ""
            before.endsWith("\n\n") -> ""
            before.endsWith("\n") -> "\n"
            else -> "\n\n"
        }
        val suffix = when {
            after.isEmpty() -> "\n"
            after.startsWith("\n") -> "\n"
            else -> "\n\n"
        }

        val caret = start + prefix.length + snippet.length
        return MarkdownTextEdit(text = before + prefix + snippet + suffix + after, cursor = caret)
    }
}

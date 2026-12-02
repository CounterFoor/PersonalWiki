package com.asd.plume.shell

/**
 * 单实例控制协议（design D12）：**一行扁平 JSON**，最多 8 KiB。
 *
 * 请求：`{"v":1,"token":"...","op":"open","paths":["C:\\notes\\a.md"]}`
 * 响应：`{"v":1,"ok":true,"opened":1,"reason":"..."}`
 * `instance.json`：`{"v":1,"port":54321,"token":"...","pid":1234,"startedAt":...,"session":"Console","appVersion":"..."}`
 *
 * 为什么手写编解码而不是 kotlinx.serialization：协议只有固定几个字段，手写能精确控制
 * 「超长行 / 非扁平结构 / 类型不符」这些坏输入的行为（D12 要求 token 与版本校验），
 * 而多一个序列化依赖对两个端点的私有协议没有收益。全部是纯函数，直接单测。
 *
 * token 只能防「误连」和端口扫描，防不住同一用户下的恶意进程（那种进程本来就能读库），
 * 这一点在文档里如实写了（D12 威胁模型）。
 */
object ControlProtocol {

    /** 协议版本；不匹配时第二实例提示升级，而不是硬解析。 */
    const val VERSION = 1

    /** 一行最多 8 KiB；超长直接判坏，避免恶意/异常客户端把内存吃满。 */
    const val MAX_LINE_BYTES = 8 * 1024

    /** 一次转发最多 8 个路径；与 [DesktopArgs.MAX_OPEN_PATHS] 保持一致。 */
    const val MAX_PATHS = 8

    /**
     * 数组在内部先拼成一个字符串再拆开：协议只允许 `paths: [String]`，
     * 用 NUL 当分隔符（真实文件路径不可能包含 NUL）。
     */
    private const val PATH_SEPARATOR = '\u0000'

    enum class Op(val wire: String) {
        FOCUS("focus"),
        OPEN("open"),
        ASSOCIATE("associate"),
        UNASSOCIATE("unassociate");

        companion object {
            fun fromWire(raw: String): Op? = entries.firstOrNull { it.wire == raw }
        }
    }

    data class Request(
        val version: Int = VERSION,
        val token: String,
        val op: Op,
        val paths: List<String> = emptyList()
    )

    data class Response(
        val version: Int = VERSION,
        val ok: Boolean,
        val opened: Int = 0,
        val reason: String? = null
    )

    /** `instance.json` 的内容，字段含义见 design §6.2。 */
    data class InstanceInfo(
        val version: Int = VERSION,
        val port: Int,
        val token: String,
        val pid: Long = 0,
        val startedAt: Long = 0,
        val session: String = "",
        val appVersion: String = ""
    )

    /** 解码结果：坏输入带原因返回，而不是抛异常（网络线程上不能靠异常控流）。 */
    sealed interface Decoded<out T> {
        data class Ok<T>(val value: T) : Decoded<T>
        data class Invalid(val reason: String) : Decoded<Nothing>
    }

    fun encodeRequest(request: Request): String {
        val fields = mutableListOf(
            "v" to request.version.toString(),
            "token" to quote(request.token),
            "op" to quote(request.op.wire)
        )
        fields += "paths" to request.paths.joinToString(",", prefix = "[", postfix = "]") { quote(it) }
        return line(fields)
    }

    fun decodeRequest(line: String): Decoded<Request> {
        if (isOversize(line)) return Decoded.Invalid(REASON_OVERSIZE)
        val map = FlatJson(line).parse() ?: return Decoded.Invalid(REASON_MALFORMED)
        val version = map["v"]?.toIntOrNull() ?: return Decoded.Invalid(REASON_VERSION)
        if (version != VERSION) return Decoded.Invalid(REASON_VERSION)
        val token = map["token"]?.takeIf { it.isNotBlank() } ?: return Decoded.Invalid(REASON_TOKEN)
        val op = map["op"]?.let { Op.fromWire(it) } ?: return Decoded.Invalid(REASON_OP)
        val paths = map["paths"]?.split(PATH_SEPARATOR)?.filter { it.isNotEmpty() } ?: emptyList()
        if (paths.size > MAX_PATHS) return Decoded.Invalid(REASON_PATHS)
        if (op == Op.OPEN && paths.isEmpty()) return Decoded.Invalid(REASON_PATHS)
        if (op != Op.OPEN && paths.isNotEmpty()) return Decoded.Invalid(REASON_PATHS)
        return Decoded.Ok(Request(version, token, op, paths))
    }

    fun encodeResponse(response: Response): String {
        val fields = mutableListOf(
            "v" to response.version.toString(),
            "ok" to response.ok.toString(),
            "opened" to response.opened.toString()
        )
        response.reason?.let { fields += "reason" to quote(it) }
        return line(fields)
    }

    fun decodeResponse(line: String): Decoded<Response> {
        if (isOversize(line)) return Decoded.Invalid(REASON_OVERSIZE)
        val map = FlatJson(line).parse() ?: return Decoded.Invalid(REASON_MALFORMED)
        val version = map["v"]?.toIntOrNull() ?: return Decoded.Invalid(REASON_VERSION)
        if (version != VERSION) return Decoded.Invalid(REASON_VERSION)
        val ok = when (map["ok"]) {
            "true" -> true
            "false" -> false
            else -> return Decoded.Invalid(REASON_MALFORMED)
        }
        val opened = map["opened"]?.toIntOrNull() ?: 0
        return Decoded.Ok(Response(version, ok, opened, map["reason"]))
    }

    fun encodeInstance(info: InstanceInfo): String = line(
        listOf(
            "v" to info.version.toString(),
            "port" to info.port.toString(),
            "token" to quote(info.token),
            "pid" to info.pid.toString(),
            "startedAt" to info.startedAt.toString(),
            "session" to quote(info.session),
            "appVersion" to quote(info.appVersion)
        )
    )

    /**
     * 读 `instance.json`。这里**不做版本相等校验**：调用方需要先拿到运行中实例的版本号，
     * 才能给出「版本不一致，请先退出旧版羽记」这种可操作的提示（D13）。
     */
    fun decodeInstance(line: String): InstanceInfo? {
        if (isOversize(line)) return null
        val map = FlatJson(line).parse() ?: return null
        val version = map["v"]?.toIntOrNull() ?: return null
        val port = map["port"]?.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        val token = map["token"]?.takeIf { it.isNotBlank() } ?: return null
        return InstanceInfo(
            version = version,
            port = port,
            token = token,
            pid = map["pid"]?.toLongOrNull() ?: 0L,
            startedAt = map["startedAt"]?.toLongOrNull() ?: 0L,
            session = map["session"] ?: "",
            appVersion = map["appVersion"] ?: ""
        )
    }

    const val REASON_OVERSIZE = "oversize"
    const val REASON_MALFORMED = "malformed"
    const val REASON_VERSION = "version"
    const val REASON_TOKEN = "token"
    const val REASON_OP = "op"
    const val REASON_PATHS = "paths"

    private fun isOversize(line: String): Boolean =
        line.length > MAX_LINE_BYTES || line.toByteArray(Charsets.UTF_8).size > MAX_LINE_BYTES

    private fun line(fields: List<Pair<String, String>>): String =
        fields.joinToString(separator = ",", prefix = "{", postfix = "}") { (key, raw) -> quote(key) + ":" + raw }

    private fun quote(value: String): String = buildString(value.length + 2) {
        append('"')
        for (c in value) {
            when {
                c == '"' -> append("\\\"")
                c == '\\' -> append("\\\\")
                c == '\n' -> append("\\n")
                c == '\r' -> append("\\r")
                c == '\t' -> append("\\t")
                c < ' ' -> append("\\u").append(c.code.toString(16).padStart(4, '0'))
                else -> append(c)
            }
        }
        append('"')
    }

    /**
     * 只解析「扁平对象 + 字符串数组」的极简 JSON 子集。
     *
     * 明确拒绝：嵌套对象、对象数组、`null`、浮点数（数字按原样返回字符串，调用方自行转 Int）。
     * 这些都不是控制协议会发出的形状，拒绝比半懂不懂地解析更安全。
     */
    private class FlatJson(private val text: String) {
        private var index = 0

        fun parse(): Map<String, String>? {
            skipWhitespace()
            if (!consume('{')) return null
            val out = LinkedHashMap<String, String>()
            skipWhitespace()
            if (consume('}')) return if (reachedEnd()) out else null
            while (true) {
                skipWhitespace()
                val key = readString() ?: return null
                skipWhitespace()
                if (!consume(':')) return null
                skipWhitespace()
                out[key] = readValue() ?: return null
                skipWhitespace()
                when {
                    consume(',') -> Unit
                    consume('}') -> return if (reachedEnd()) out else null
                    else -> return null
                }
            }
        }

        private fun readValue(): String? = when (peek()) {
            '"' -> readString()
            '[' -> readStringArray()?.joinToString(PATH_SEPARATOR.toString())
            't' -> readLiteral("true")
            'f' -> readLiteral("false")
            else -> readNumber()
        }

        private fun readStringArray(): List<String>? {
            if (!consume('[')) return null
            val items = mutableListOf<String>()
            skipWhitespace()
            if (consume(']')) return items
            while (true) {
                skipWhitespace()
                items += readString() ?: return null
                skipWhitespace()
                when {
                    consume(',') -> Unit
                    consume(']') -> return items
                    else -> return null
                }
            }
        }

        private fun readLiteral(literal: String): String? {
            if (!text.startsWith(literal, index)) return null
            index += literal.length
            return literal
        }

        private fun readNumber(): String? {
            val start = index
            if (peek() == '-') index++
            val digitsStart = index
            while (peek() in '0'..'9') index++
            if (index == digitsStart) {
                index = start
                return null
            }
            if (peek() == '.') {
                index++
                while (peek() in '0'..'9') index++
                return null
            }
            if (peek() == 'e' || peek() == 'E') {
                return null
            }
            return text.substring(start, index)
        }

        private fun readString(): String? {
            if (!consume('"')) return null
            val out = StringBuilder()
            while (index < text.length) {
                when (val c = text[index++]) {
                    '"' -> return out.toString()
                    '\\' -> {
                        if (index >= text.length) return null
                        when (val escaped = text[index++]) {
                            '"' -> out.append('"')
                            '\\' -> out.append('\\')
                            '/' -> out.append('/')
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                if (index + 4 > text.length) return null
                                val hex = text.substring(index, index + 4)
                                val code = hex.toIntOrNull(16) ?: return null
                                index += 4
                                out.append(code.toChar())
                            }

                            else -> return null
                        }
                    }

                    else -> out.append(c)
                }
            }
            return null
        }

        private fun peek(): Char = if (index < text.length) text[index] else '\u0000'

        private fun consume(c: Char): Boolean = if (peek() == c) {
            index++
            true
        } else {
            false
        }

        private fun skipWhitespace() {
            while (index < text.length && text[index].isWhitespace()) index++
        }

        private fun reachedEnd(): Boolean {
            skipWhitespace()
            return index == text.length
        }
    }
}

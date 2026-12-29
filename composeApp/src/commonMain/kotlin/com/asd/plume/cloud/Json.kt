package com.asd.plume.cloud

/**
 * 云端同步层的 JSON 编解码器。
 *
 * 纯 Kotlin 手写（只用 stdlib），不依赖 kotlinx.serialization / 平台 API：
 * - 解析严格遵循 RFC 8259：拒绝尾随字符、未闭合字符串、非法转义、前导 0、尾随逗号；
 * - `\uXXXX` 支持 UTF-16 代理对，拒绝未配对的孤立代理；
 * - 数字保留原始文本（[JsonNumber.raw]），整数按 Long 读取，非整数按 Double 读取；
 * - 序列化时转义引号、反斜杠、控制字符，并转义孤立代理，中文与 emoji 原样输出（UTF-8）。
 */
class CloudFormatException(message: String, cause: Throwable? = null) : Exception(message, cause)

sealed interface JsonValue {
    /** 紧凑 JSON 文本。 */
    fun toJsonString(): String
}

data class JsonObject(val fields: Map<String, JsonValue> = emptyMap()) : JsonValue {

    val size: Int get() = fields.size

    operator fun get(key: String): JsonValue? = fields[key]

    fun containsKey(key: String): Boolean = fields.containsKey(key)

    fun require(key: String): JsonValue =
        fields[key] ?: throw CloudFormatException("JSON 对象缺少字段 \"$key\"")

    /** 字段是 JSON null 或不存在时返回 null；存在但不是字符串时抛 [CloudFormatException]。 */
    fun stringOrNull(key: String): String? = when (val v = fields[key]) {
        null, JsonNull -> null
        else -> v.asString()
    }

    fun string(key: String): String = require(key).asString()

    fun longOrNull(key: String): Long? = when (val v = fields[key]) {
        null, JsonNull -> null
        else -> v.asLong()
    }

    fun long(key: String): Long = require(key).asLong()

    fun intOrNull(key: String): Int? = longOrNull(key)?.let { value ->
        if (value < Int.MIN_VALUE || value > Int.MAX_VALUE) {
            throw CloudFormatException("字段 \"$key\" 超出 Int 范围: $value")
        }
        value.toInt()
    }

    fun int(key: String): Int = intOrNull(key) ?: throw CloudFormatException("JSON 对象缺少字段 \"$key\"")

    fun doubleOrNull(key: String): Double? = when (val v = fields[key]) {
        null, JsonNull -> null
        else -> v.asDouble()
    }

    fun boolOrNull(key: String): Boolean? = when (val v = fields[key]) {
        null, JsonNull -> null
        else -> v.asBool()
    }

    fun bool(key: String, default: Boolean = false): Boolean = boolOrNull(key) ?: default

    fun objOrNull(key: String): JsonObject? = when (val v = fields[key]) {
        null, JsonNull -> null
        else -> v.asObject()
    }

    fun obj(key: String): JsonObject = require(key).asObject()

    /** 字段不存在或为 null 时返回空数组；类型不对时抛 [CloudFormatException]。 */
    fun arrayOrEmpty(key: String): JsonArray = when (val v = fields[key]) {
        null, JsonNull -> JsonArray(emptyList())
        else -> v.asArray()
    }

    fun array(key: String): JsonArray = require(key).asArray()

    /** 字段不存在或为 null 时返回 null；类型不对时抛 [CloudFormatException]。 */
    fun arrayOrNull(key: String): JsonArray? = when (val v = fields[key]) {
        null, JsonNull -> null
        else -> v.asArray()
    }

    override fun toJsonString(): String = buildString {
        append('{')
        var first = true
        for ((key, value) in fields) {
            if (!first) append(',')
            first = false
            appendJsonString(key)
            append(':')
            append(value.toJsonString())
        }
        append('}')
    }
}

data class JsonArray(val items: List<JsonValue> = emptyList()) : JsonValue {

    val size: Int get() = items.size

    operator fun get(index: Int): JsonValue = items[index]

    override fun toJsonString(): String = buildString {
        append('[')
        items.forEachIndexed { index, value ->
            if (index > 0) append(',')
            append(value.toJsonString())
        }
        append(']')
    }
}

data class JsonString(val value: String) : JsonValue {
    override fun toJsonString(): String = buildString { appendJsonString(value) }
}

/**
 * JSON 数字，保留源文本 [raw] 以便无损往返。
 *
 * 整数（没有小数点和指数）用 [asLong] 读取；需要浮点时用 [asDouble]。
 */
data class JsonNumber(val raw: String) : JsonValue {

    override fun toJsonString(): String = raw

    /** 是否为整数值（数学意义上；`1e3` 也算整数）。 */
    val isIntegral: Boolean
        get() {
            if (raw.none { it == '.' || it == 'e' || it == 'E' }) return true
            val d = raw.toDoubleOrNull() ?: return false
            return d.isFinite() && d == kotlin.math.floor(d) && d >= -9.223372036854776E18 && d <= 9.223372036854776E18
        }

    fun toLong(): Long {
        raw.toLongOrNull()?.let { return it }
        val d = raw.toDoubleOrNull() ?: throw CloudFormatException("无效的 JSON 数字: $raw")
        if (!d.isFinite() || d != kotlin.math.floor(d) || d < Long.MIN_VALUE || d > Long.MAX_VALUE) {
            throw CloudFormatException("JSON 数字不是整数: $raw")
        }
        return d.toLong()
    }
}

data class JsonBool(val value: Boolean) : JsonValue {
    override fun toJsonString(): String = if (value) "true" else "false"
}

data object JsonNull : JsonValue {
    override fun toJsonString(): String = "null"
}

// ------------------------------------------------------------------ 类型化访问

private fun JsonValue.typeName(): String = when (this) {
    is JsonObject -> "对象"
    is JsonArray -> "数组"
    is JsonString -> "字符串"
    is JsonNumber -> "数字"
    is JsonBool -> "布尔值"
    JsonNull -> "null"
}

fun JsonValue.asObject(): JsonObject =
    this as? JsonObject ?: throw CloudFormatException("期望 JSON 对象，实际是${typeName()}")

fun JsonValue.asArray(): JsonArray =
    this as? JsonArray ?: throw CloudFormatException("期望 JSON 数组，实际是${typeName()}")

fun JsonValue.asString(): String =
    (this as? JsonString)?.value ?: throw CloudFormatException("期望 JSON 字符串，实际是${typeName()}")

/** JSON null 返回 null；字符串返回值；其它类型抛 [CloudFormatException]。 */
fun JsonValue.asStringOrNull(): String? = when (this) {
    JsonNull -> null
    is JsonString -> value
    else -> throw CloudFormatException("期望 JSON 字符串或 null，实际是${typeName()}")
}

fun JsonValue.asLong(): Long =
    (this as? JsonNumber)?.toLong() ?: throw CloudFormatException("期望 JSON 整数，实际是${typeName()}")

fun JsonValue.asDouble(): Double {
    val number = this as? JsonNumber ?: throw CloudFormatException("期望 JSON 数字，实际是${typeName()}")
    return number.raw.toDoubleOrNull() ?: throw CloudFormatException("无效的 JSON 数字: ${number.raw}")
}

fun JsonValue.asBool(): Boolean =
    (this as? JsonBool)?.value ?: throw CloudFormatException("期望 JSON 布尔值，实际是${typeName()}")

/** 读取字符串数组；元素不是字符串时抛 [CloudFormatException]。 */
fun JsonArray.asStringList(): List<String> = items.map { it.asString() }

/** 读取对象数组；元素不是对象时抛 [CloudFormatException]。 */
fun JsonArray.asObjectList(): List<JsonObject> = items.map { it.asObject() }

// ------------------------------------------------------------------ 构建器

fun jsonObject(vararg pairs: Pair<String, JsonValue>): JsonObject {
    val map = LinkedHashMap<String, JsonValue>()
    for ((key, value) in pairs) map[key] = value
    return JsonObject(map)
}

fun jsonArray(vararg items: JsonValue): JsonArray = JsonArray(items.toList())

class JsonObjectBuilder {
    private val fields = LinkedHashMap<String, JsonValue>()

    fun put(key: String, value: JsonValue) {
        fields[key] = value
    }

    fun putNull(key: String) = put(key, JsonNull)

    /** 字符串或 null（null 写成 JSON null）。与 `put(String, String)` 不能同时存在：JVM 签名相同。 */
    fun put(key: String, value: String?) {
        if (value == null) putNull(key) else put(key, JsonString(value))
    }
    fun put(key: String, value: Long) = put(key, JsonNumber(value.toString()))
    fun put(key: String, value: Int) = put(key, JsonNumber(value.toString()))
    fun put(key: String, value: Boolean) = put(key, JsonBool(value))
    fun put(key: String, value: Double) {
        if (!value.isFinite()) throw CloudFormatException("JSON 不支持非有限浮点数: $value")
        put(key, JsonNumber(value.toString()))
    }

    fun putObject(key: String, block: JsonObjectBuilder.() -> Unit) =
        put(key, buildJsonObject(block))

    fun putArray(key: String, block: JsonArrayBuilder.() -> Unit) =
        put(key, buildJsonArray(block))

    fun build(): JsonObject = JsonObject(LinkedHashMap(fields))
}

class JsonArrayBuilder {
    private val items = ArrayList<JsonValue>()

    fun add(value: JsonValue) {
        items.add(value)
    }

    fun add(value: String) = add(JsonString(value))
    fun add(value: Long) = add(JsonNumber(value.toString()))
    fun add(value: Int) = add(JsonNumber(value.toString()))
    fun add(value: Boolean) = add(JsonBool(value))

    fun addObject(block: JsonObjectBuilder.() -> Unit) = add(buildJsonObject(block))
    fun addArray(block: JsonArrayBuilder.() -> Unit) = add(buildJsonArray(block))

    fun build(): JsonArray = JsonArray(items)
}

fun buildJsonObject(block: JsonObjectBuilder.() -> Unit): JsonObject =
    JsonObjectBuilder().apply(block).build()

fun buildJsonArray(block: JsonArrayBuilder.() -> Unit): JsonArray =
    JsonArrayBuilder().apply(block).build()

// ------------------------------------------------------------------ 解析入口

object Json {

    /** 解析一个完整 JSON 文本；尾部空白之外还有任何字符都报错。 */
    fun parse(text: String): JsonValue {
        val parser = JsonParser(text)
        val value = parser.parseValue()
        parser.skipWhitespace()
        if (!parser.atEnd()) {
            throw CloudFormatException("JSON 尾部存在多余字符（位置 ${parser.pos}）")
        }
        return value
    }

    fun parseObject(text: String): JsonObject = parse(text).asObject()

    fun parseArray(text: String): JsonArray = parse(text).asArray()
}

private fun StringBuilder.appendJsonString(value: String) {
    append('"')
    var i = 0
    while (i < value.length) {
        val c = value[i]
        when {
            c == '"' -> append("\\\"")
            c == '\\' -> append("\\\\")
            c == '\b' -> append("\\b")
            c == '\u000C' -> append("\\f")
            c == '\n' -> append("\\n")
            c == '\r' -> append("\\r")
            c == '\t' -> append("\\t")
            c.code < 0x20 -> {
                append("\\u")
                appendHex4(c.code)
            }
            c.isHighSurrogate() -> {
                // 成对的高低位代理原样输出；孤立的高位代理转义，保证输出是合法 UTF-16/UTF-8。
                val next = if (i + 1 < value.length) value[i + 1] else null
                if (next != null && next.isLowSurrogate()) {
                    append(c)
                    append(next)
                    i++
                } else {
                    append("\\u")
                    appendHex4(c.code)
                }
            }
            c.isLowSurrogate() -> {
                // 走到这里说明它前面没有高位代理（成对的已被上一分支整体消费）。
                append("\\u")
                appendHex4(c.code)
            }
            else -> append(c)
        }
        i++
    }
    append('"')
}

private fun StringBuilder.appendHex4(code: Int) {
    val digits = "0123456789abcdef"
    append(digits[(code shr 12) and 0xF])
    append(digits[(code shr 8) and 0xF])
    append(digits[(code shr 4) and 0xF])
    append(digits[code and 0xF])
}

private class JsonParser(private val text: String) {

    var pos: Int = 0
        private set

    private var depth: Int = 0

    fun atEnd(): Boolean = pos >= text.length

    fun skipWhitespace() {
        while (pos < text.length) {
            val c = text[pos]
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r') pos++ else break
        }
    }

    fun parseValue(): JsonValue {
        skipWhitespace()
        if (pos >= text.length) fail("JSON 意外结束")
        return when (val c = text[pos]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> JsonString(parseString())
            't' -> {
                expectLiteral("true")
                JsonBool(true)
            }
            'f' -> {
                expectLiteral("false")
                JsonBool(false)
            }
            'n' -> {
                expectLiteral("null")
                JsonNull
            }
            else -> if (c == '-' || c in '0'..'9') parseNumber() else fail("非法字符 '$c'")
        }
    }

    private fun parseObject(): JsonObject {
        enter()
        pos++ // '{'
        val fields = LinkedHashMap<String, JsonValue>()
        skipWhitespace()
        if (peek() == '}') {
            pos++
            depth--
            return JsonObject(fields)
        }
        while (true) {
            skipWhitespace()
            if (peek() != '"') fail("对象的键必须是字符串")
            val key = parseString()
            skipWhitespace()
            if (peek() != ':') fail("对象键后缺少 ':'")
            pos++
            val value = parseValue()
            fields[key] = value
            skipWhitespace()
            when (val c = peek()) {
                ',' -> {
                    pos++
                }
                '}' -> {
                    pos++
                    depth--
                    return JsonObject(fields)
                }
                null -> fail("对象未闭合")
                else -> fail("对象中出现意外字符 '$c'")
            }
        }
    }

    private fun parseArray(): JsonArray {
        enter()
        pos++ // '['
        val items = ArrayList<JsonValue>()
        skipWhitespace()
        if (peek() == ']') {
            pos++
            depth--
            return JsonArray(items)
        }
        while (true) {
            val value = parseValue()
            items.add(value)
            skipWhitespace()
            when (val c = peek()) {
                ',' -> {
                    pos++
                }
                ']' -> {
                    pos++
                    depth--
                    return JsonArray(items)
                }
                null -> fail("数组未闭合")
                else -> fail("数组中出现意外字符 '$c'")
            }
        }
    }

    private fun parseString(): String {
        // 调用方已确认 text[pos] == '"'
        pos++
        val sb = StringBuilder()
        while (true) {
            if (pos >= text.length) fail("字符串未闭合")
            val c = text[pos++]
            when {
                c == '"' -> return sb.toString()
                c == '\\' -> {
                    if (pos >= text.length) fail("字符串转义不完整")
                    when (val escape = text[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            val code = readHex4()
                            if (code in 0xD800..0xDBFF) {
                                // 高代理必须紧跟 \uXXXX 低代理，组成一个码点。
                                if (pos + 1 < text.length && text[pos] == '\\' && text[pos + 1] == 'u') {
                                    pos += 2
                                    val low = readHex4()
                                    if (low !in 0xDC00..0xDFFF) fail("非法的 UTF-16 代理对")
                                    sb.append(code.toChar())
                                    sb.append(low.toChar())
                                } else {
                                    fail("未配对的 UTF-16 高代理: \\u${code.toString(16)}")
                                }
                            } else if (code in 0xDC00..0xDFFF) {
                                fail("未配对的 UTF-16 低代理: \\u${code.toString(16)}")
                            } else {
                                sb.append(code.toChar())
                            }
                        }
                        else -> fail("非法转义序列 '\\$escape'")
                    }
                }
                c.code < 0x20 -> fail("字符串中出现未转义的控制字符 (U+${c.code.toString(16)})")
                else -> sb.append(c)
            }
        }
    }

    private fun readHex4(): Int {
        if (pos + 4 > text.length) fail("\\u 转义不完整")
        var value = 0
        repeat(4) {
            val h = text[pos++]
            val digit = when (h) {
                in '0'..'9' -> h - '0'
                in 'a'..'f' -> h - 'a' + 10
                in 'A'..'F' -> h - 'A' + 10
                else -> fail("\\u 转义中出现非法十六进制字符 '$h'")
            }
            value = (value shl 4) or digit
        }
        return value
    }

    private fun parseNumber(): JsonNumber {
        val start = pos
        if (peek() == '-') pos++
        when (val first = peek()) {
            '0' -> {
                pos++
                if (peek()?.let { it in '0'..'9' } == true) fail("JSON 数字不能有前导 0")
            }
            in '1'..'9' -> {
                pos++
                while (peek()?.let { it in '0'..'9' } == true) pos++
            }
            else -> fail("非法的 JSON 数字${if (first != null) "（位置 $pos）" else "（意外结束）"}")
        }
        if (peek() == '.') {
            pos++
            if (peek()?.let { it in '0'..'9' } != true) fail("小数点后缺少数字")
            while (peek()?.let { it in '0'..'9' } == true) pos++
        }
        if (peek() == 'e' || peek() == 'E') {
            pos++
            if (peek() == '+' || peek() == '-') pos++
            if (peek()?.let { it in '0'..'9' } != true) fail("指数部分缺少数字")
            while (peek()?.let { it in '0'..'9' } == true) pos++
        }
        return JsonNumber(text.substring(start, pos))
    }

    private fun expectLiteral(literal: String) {
        if (pos + literal.length > text.length || text.regionMatches(pos, literal, 0, literal.length).not()) {
            fail("非法的字面量（期望 $literal）")
        }
        pos += literal.length
    }

    private fun peek(): Char? = if (pos < text.length) text[pos] else null

    private fun enter() {
        depth++
        if (depth > MAX_DEPTH) fail("JSON 嵌套过深（超过 $MAX_DEPTH 层）")
    }

    private fun fail(message: String): Nothing = throw CloudFormatException("$message（位置 $pos）")

    private companion object {
        const val MAX_DEPTH = 256
    }
}

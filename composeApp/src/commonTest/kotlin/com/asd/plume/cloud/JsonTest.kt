package com.asd.plume.cloud

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JsonTest {

    @Test
    fun parsesPrimitivesAndContainers() {
        assertEquals(JsonNull, Json.parse("null"))
        assertEquals(JsonBool(true), Json.parse("true"))
        assertEquals(JsonBool(false), Json.parse("false"))
        assertEquals(JsonString("hi"), Json.parse("\"hi\""))
        assertEquals(JsonNumber("42"), Json.parse("42"))
        assertEquals(JsonNumber("-7"), Json.parse("-7"))
        assertEquals(42L, Json.parse("42").asLong())
        assertEquals(2.5, Json.parse("2.5").asDouble(), 0.0)
        assertEquals(1000L, Json.parse("1e3").asLong())
        assertEquals(1000.0, Json.parse("1e3").asDouble(), 0.0)
        assertTrue(Json.parse("[1, 2, 3]") is JsonArray)
        assertTrue(Json.parse("{\"a\": 1}") is JsonObject)
    }

    @Test
    fun roundTripsComplexDocument() {
        val original = buildJsonObject {
            put("name", "测试 \"quoted\" \\ slash\ttab\nnewline")
            put("count", 42L)
            put("ratio", 0.25)
            put("ok", true)
            put("nothing", JsonNull)
            putArray("list") {
                add(1L)
                add("two")
                add(buildJsonObject { put("nested", false) })
            }
        }
        val text = original.toJsonString()
        val parsed = Json.parse(text)
        assertEquals(original, parsed)
        assertEquals("测试 \"quoted\" \\ slash\ttab\nnewline", parsed.asObject().string("name"))
        assertEquals(42L, parsed.asObject().long("count"))
        assertEquals(0.25, parsed.asObject().doubleOrNull("ratio") ?: 0.0)
        assertEquals(true, parsed.asObject().bool("ok"))
        assertTrue(parsed.asObject()["nothing"] is JsonNull)
        assertEquals(3, parsed.asObject().array("list").size)
    }

    @Test
    fun escapesControlCharactersAndQuotes() {
        val text = buildJsonObject {
            put("s", "a\"b\\c\nd\re\tf\u0000g\u0008h\u000C")
        }.toJsonString()
        // No raw control characters may appear in the serialized text.
        assertTrue(text.none { it.code < 0x20 })
        assertTrue(text.contains("\\\""))
        assertTrue(text.contains("\\\\"))
        assertTrue(text.contains("\\n"))
        assertTrue(text.contains("\\u0000"))
        assertEquals("a\"b\\c\nd\re\tf\u0000g\u0008h\u000C", Json.parse(text).asObject().string("s"))
    }

    @Test
    fun unicodeEscapesAndSurrogatePairs() {
        // \u4f60\u597d = 你好
        assertEquals("你好", Json.parse("\"\\u4f60\\u597d\"").asString())
        // \uD83D\uDE00 = 😀 (surrogate pair)
        val emoji = Json.parse("\"\\uD83D\\uDE00\"").asString()
        assertEquals("😀", emoji)
        assertEquals(2, emoji.length) // UTF-16 surrogate pair
        // Non-escaped UTF-8 characters parse directly and re-serialize.
        val direct = Json.parse("\"你好😀\"")
        assertEquals("你好😀", direct.asString())
        val serialized = JsonString("你好😀").toJsonString()
        assertEquals("你好😀", Json.parse(serialized).asString())
    }

    @Test
    fun parsesNumbersAsLongOrDouble() {
        val obj = Json.parse("{\"a\": 9223372036854775807, \"b\": 1.5, \"c\": -0.0, \"d\": 1e-3}").asObject()
        assertEquals(Long.MAX_VALUE, obj.long("a"))
        assertEquals(Long.MAX_VALUE, obj.longOrNull("a"))
        assertFailsWith<CloudFormatException> { obj.longOrNull("b") }
        assertEquals(1.5, obj.doubleOrNull("b") ?: 0.0, 0.0)
        assertEquals(0.001, obj.doubleOrNull("d") ?: 0.0, 1e-12)
        // A double-typed string serializes back and still parses equal.
        val n = JsonNumber("1.5")
        assertEquals(1.5, Json.parse(n.toJsonString()).asDouble(), 0.0)
    }

    @Test
    fun rejectsMalformedInput() {
        val bad = listOf(
            "",
            "   ",
            "{",
            "{\"a\":1",
            "{\"a\":1} trailing",
            "{\"a\":1}{\"b\":2}",
            "{\"a\":\"unterminated}",
            "{\"a\":\"bad\\escape\"}",
            "{\"a\":\"bad\\u12\"}",
            "{\"a\":\"lone\\uD83D\"}",
            "[1,]",
            "[1 2]",
            "{\"a\":}",
            "{\"a\" 1}",
            "{a: 1}",
            "tru",
            "nul",
            "01",
            "1.",
            "\"\\x\"",
        )
        for (text in bad) {
            assertFailsWith<CloudFormatException>("expected failure for: $text") { Json.parse(text) }
        }
    }

    @Test
    fun typedAccessorsValidateTypes() {
        val obj = Json.parse("{\"s\":\"x\",\"n\":3,\"b\":true,\"arr\":[1,2],\"obj\":{}}").asObject()
        assertEquals("x", obj.string("s"))
        assertEquals("x", obj.stringOrNull("s"))
        assertNull(obj.stringOrNull("missing"))
        assertEquals(3L, obj.long("n"))
        assertNull(obj.longOrNull("missing"))
        assertFailsWith<CloudFormatException> { obj.longOrNull("s") }
        assertEquals(true, obj.bool("b"))
        assertFailsWith<CloudFormatException> { obj.long("s") }
        assertFailsWith<CloudFormatException> { obj.string("n") }
        assertFailsWith<CloudFormatException> { obj.asString() }
        assertFailsWith<CloudFormatException> { obj.array("s") }
        assertFailsWith<CloudFormatException> { obj.objOrNull("arr") }
        assertNull(obj.arrayOrNull("missing"))
        assertFailsWith<CloudFormatException> { obj.arrayOrNull("s") }
        // Wrong type for the top-level target.
        assertFailsWith<CloudFormatException> { Json.parse("[]").asObject() }
        assertFailsWith<CloudFormatException> { Json.parse("{}").asArray() }
    }

    @Test
    fun buildersProduceExpectedValues() {
        val obj = buildJsonObject {
            put("a", "x")
            put("b", 1)
            put("c", 2L)
            put("d", true)
            put("e", JsonNull)
            putArray("arr") {
                add("s")
                add(1)
                addObject { put("k", "v") }
            }
            putObject("nested") { put("z", 9L) }
        }
        assertEquals("x", obj.string("a"))
        assertEquals(1L, obj.long("b"))
        assertEquals(2L, obj.long("c"))
        assertEquals(true, obj.bool("d"))
        assertEquals(3, obj.array("arr").size)
        assertEquals("v", obj.array("arr").items[2].asObject().string("k"))
        assertEquals(9L, obj.obj("nested").long("z"))
        assertEquals("x", JsonObject(mapOf("a" to JsonString("x"))).string("a"))
        assertEquals(listOf(JsonString("p"), JsonString("q")), JsonArray(listOf(JsonString("p"), JsonString("q"))).items)
    }
}

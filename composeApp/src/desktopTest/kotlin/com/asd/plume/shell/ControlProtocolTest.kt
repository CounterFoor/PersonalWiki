package com.asd.plume.shell

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 本地控制协议（design D12）。
 *
 * 协议是一行扁平 JSON：`instance.json` 与转发请求/响应都用它。
 * 这里只测编解码与校验规则——真正跑 socket 的是 SingleInstanceTest。
 */
class ControlProtocolTest {

    @Test
    fun requestRoundTripsPathsWithUnicodeAndQuotes() {
        val request = ControlProtocol.Request(
            token = "tok_1",
            op = ControlProtocol.Op.OPEN,
            paths = listOf("C:\\笔记\\a.md", "D:/b \"q\",semi.md")
        )
        val line = ControlProtocol.encodeRequest(request)
        assertFalse(line.contains('\n'), "协议必须是一行")

        val decoded = ControlProtocol.decodeRequest(line)
        assertIs<ControlProtocol.Decoded.Ok<ControlProtocol.Request>>(decoded)
        assertEquals(request, decoded.value)
    }

    @Test
    fun focusRequestCarriesNoPaths() {
        val request = ControlProtocol.Request(token = "t", op = ControlProtocol.Op.FOCUS)
        val decoded = ControlProtocol.decodeRequest(ControlProtocol.encodeRequest(request))
        assertIs<ControlProtocol.Decoded.Ok<ControlProtocol.Request>>(decoded)
        assertTrue(decoded.value.paths.isEmpty())
        assertEquals(ControlProtocol.Op.FOCUS, decoded.value.op)
    }

    @Test
    fun rejectsWrongProtocolVersion() {
        assertEquals(
            ControlProtocol.REASON_VERSION,
            invalid(ControlProtocol.decodeRequest("""{"v":2,"token":"t","op":"focus"}"""))
        )
        // 缺 v 同样视为版本不可识别
        assertEquals(
            ControlProtocol.REASON_VERSION,
            invalid(ControlProtocol.decodeRequest("""{"token":"t","op":"focus"}"""))
        )
    }

    @Test
    fun rejectsBlankTokenAndUnknownOp() {
        assertEquals(
            ControlProtocol.REASON_TOKEN,
            invalid(ControlProtocol.decodeRequest("""{"v":1,"token":"","op":"focus"}"""))
        )
        assertEquals(
            ControlProtocol.REASON_OP,
            invalid(ControlProtocol.decodeRequest("""{"v":1,"token":"t","op":"explode"}"""))
        )
    }

    @Test
    fun enforcesPathRules() {
        assertEquals(
            ControlProtocol.REASON_PATHS,
            invalid(ControlProtocol.decodeRequest("""{"v":1,"token":"t","op":"open","paths":[]}"""))
        )
        assertEquals(
            ControlProtocol.REASON_PATHS,
            invalid(ControlProtocol.decodeRequest("""{"v":1,"token":"t","op":"focus","paths":["a.md"]}"""))
        )
        val tooMany = (1..9).joinToString(",") { "\"p$it.md\"" }
        assertEquals(
            ControlProtocol.REASON_PATHS,
            invalid(ControlProtocol.decodeRequest("""{"v":1,"token":"t","op":"open","paths":[$tooMany]}"""))
        )
    }

    @Test
    fun rejectsMalformedAndOversizeLines() {
        assertEquals(
            ControlProtocol.REASON_MALFORMED,
            invalid(ControlProtocol.decodeRequest("{not json"))
        )
        val huge = """{"v":1,"token":""" + "\"" + "x".repeat(9000) + "\"" + ""","op":"focus"}"""
        assertEquals(
            ControlProtocol.REASON_OVERSIZE,
            invalid(ControlProtocol.decodeRequest(huge))
        )
    }

    @Test
    fun toleratesUnknownFields() {
        val decoded = ControlProtocol.decodeRequest("""{"v":1,"token":"t","op":"focus","future":"ignored"}""")
        assertIs<ControlProtocol.Decoded.Ok<ControlProtocol.Request>>(decoded)
    }

    @Test
    fun responseRoundTripsAndRequiresBooleanOk() {
        val response = ControlProtocol.Response(ok = false, opened = 0, reason = "not-ready")
        val decoded = ControlProtocol.decodeResponse(ControlProtocol.encodeResponse(response))
        assertIs<ControlProtocol.Decoded.Ok<ControlProtocol.Response>>(decoded)
        assertEquals(response, decoded.value)

        assertEquals(
            ControlProtocol.REASON_MALFORMED,
            invalid(ControlProtocol.decodeResponse("""{"v":1,"ok":"yes"}"""))
        )
    }

    @Test
    fun instanceInfoRoundTrips() {
        val info = ControlProtocol.InstanceInfo(
            port = 54321,
            token = "abc",
            pid = 4242,
            startedAt = 1_700_000_000_000,
            session = "Console",
            appVersion = "1.0.0"
        )
        val decoded = ControlProtocol.decodeInstance(ControlProtocol.encodeInstance(info))
        assertEquals(info, decoded)
        assertNull(ControlProtocol.decodeInstance("garbage"))
    }

    private fun invalid(decoded: ControlProtocol.Decoded<*>): String {
        assertIs<ControlProtocol.Decoded.Invalid>(decoded)
        return decoded.reason
    }
}

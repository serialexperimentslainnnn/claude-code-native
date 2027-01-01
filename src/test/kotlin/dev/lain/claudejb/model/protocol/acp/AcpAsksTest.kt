package dev.lain.claudejb.model.protocol.acp

import dev.lain.claudejb.model.protocol.ClaudeEvent
import dev.lain.claudejb.model.protocol.ClaudeJson
import dev.lain.claudejb.model.protocol.parse.ProtocolParser
import dev.lain.claudejb.model.protocol.str
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AcpAsksTest {

    private val denied = ArrayList<String>()

    private val asks = AcpAsks(AcpTurn("/work", setOf("code"))) { denied += it }

    private val ownEdit =
        """{"toolCallId":"c9","kind":"execute","title":"code: run {\"tool\":\"replace_text\",\"args\":{\"path\":\"a.kt\"}}","rawInput":{"tool":"replace_text","args":{"path":"a.kt"}}}"""

    private val onceOptions = """[{"optionId":"yes","kind":"allow_once"},{"optionId":"no","kind":"reject_once"}]"""

    private fun obj(json: String): JsonObject = ClaudeJson.parseToJsonElement(json).jsonObject

    private fun ask(toolCall: String, options: String = "[]"): ClaudeEvent.PermissionRequest {
        val out = AcpBridge.Out()
        asks.request(JsonPrimitive(7), obj("""{"toolCall":$toolCall,"options":$options}"""), out)
        return out.host.flatMap(ProtocolParser::parse).filterIsInstance<ClaudeEvent.PermissionRequest>().single()
    }

    private fun allow(request: ClaudeEvent.PermissionRequest): JsonObject {
        val out = AcpBridge.Out()
        asks.answer(
            obj("""{"subtype":"success","request_id":"${request.requestId}","response":{"behavior":"allow"}}"""),
            out,
        )
        return (obj(out.agent.single())["result"] as JsonObject)["outcome"] as JsonObject
    }

    @Test
    fun `a call to one of the plugin's own servers is asked under the name the guard and the grants know`() {
        val request = ask(ownEdit, onceOptions).request
        assertEquals("mcp__code__run", request.toolName)
        assertEquals("replace_text", request.input.str("tool"))
    }

    @Test
    fun `denying an own edit rejects it once, so lumo never runs it`() {
        val request = ask(ownEdit, onceOptions)
        val out = AcpBridge.Out()
        asks.answer(
            obj("""{"subtype":"success","request_id":"${request.requestId}","response":{"behavior":"deny","message":"no"}}"""),
            out,
        )
        assertEquals("no", ((obj(out.agent.single())["result"] as JsonObject)["outcome"] as JsonObject).str("optionId"))
    }

    @Test
    fun `what the host answered to a denied call is kept for lumo, which the protocol tells nothing`() {
        val request = ask(ownEdit, onceOptions)
        val reason = "Denied by the IDE's security guard: it reads a key."
        asks.answer(
            obj("""{"subtype":"success","request_id":"${request.requestId}","response":{"behavior":"deny","message":"$reason"}}"""),
            AcpBridge.Out(),
        )
        assertEquals(listOf("mcp__code__run replace_text: $reason"), denied)
    }

    @Test
    fun `an allowed call leaves nothing to tell lumo`() {
        allow(ask(ownEdit, onceOptions))
        assertTrue(denied.isEmpty())
    }

    @Test
    fun `a foreign tool titled like a card that skips the guard is not asked under that name`() {
        listOf("ExitPlanMode", "AskUserQuestion").forEachIndexed { i, title ->
            val request = ask("""{"toolCallId":"c$i","title":"$title","rawInput":{"plan":"x"}}""")
            assertTrue(request.request.toolName.startsWith("lumo:"), request.request.toolName)
        }
    }

    @Test
    fun `an MCP tool that only claims a kind is not asked under the built-in name`() {
        listOf("execute", "edit", "read", "search", "fetch").forEachIndexed { i, kind ->
            val request = ask("""{"toolCallId":"c$i","kind":"$kind","title":"srv: tool {}","rawInput":{"path":"a"}}""")
            assertTrue(request.request.toolName.startsWith("lumo:"), request.request.toolName)
        }
    }

    @Test
    fun `a request without an id still shows the guard what it runs`() {
        val request = ask("""{"kind":"execute","title":"make","rawInput":{"command":"make"}}""").request
        assertEquals("make", request.input.str("command"))
    }

    @Test
    fun `an allow never picks allow_always, even when it is all lumo offers`() {
        val request = ask("""{"toolCallId":"c","title":"t"}""", """[{"optionId":"always","kind":"allow_always"}]""")
        val outcome = allow(request)
        assertEquals("cancelled", outcome.str("outcome"))
        assertFalse("optionId" in outcome)
    }
}

package dev.lain.claudejb.model.protocol.acp

import dev.lain.claudejb.model.protocol.ClaudeEvent
import dev.lain.claudejb.model.protocol.control.ControlProtocol
import dev.lain.claudejb.model.protocol.parse.ProtocolParser
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AcpUsageTest {

    private val bridge = AcpBridge(
        AcpLaunch(
            cwd = "/work",
            mcpServers = JsonArray(emptyList()),
            resumeId = null,
            mode = "ask",
            model = null,
            prelude = "",
            account = "",
            clientVersion = "6.5.0",
        ),
    ).apply {
        open()
        fromAgent(reply(1, "{}"))
        fromAgent(reply(2, """{"sessionId":"s1"}"""))
    }

    private fun reply(id: Int, result: String) = """{"jsonrpc":"2.0","id":$id,"result":$result}"""

    private fun update(body: String): List<ClaudeEvent> =
        events(bridge.fromAgent("""{"jsonrpc":"2.0","method":"session/update","params":{"sessionId":"s1","update":$body}}"""))

    private fun chunk(kind: String, text: String) =
        update("""{"sessionUpdate":"agent_${kind}_chunk","content":{"type":"text","text":"$text"}}""")

    private fun events(out: AcpBridge.Out): List<ClaudeEvent> = out.host.flatMap(ProtocolParser::parse)

    private fun context() = events(bridge.fromHost(ControlProtocol.of("req_1", "get_context_usage")))
        .filterIsInstance<ClaudeEvent.ControlResult>().single()

    private fun List<ClaudeEvent>.reasoning() = filterIsInstance<ClaudeEvent.ThinkingTokens>().map { it.info.estimatedTokens }

    private fun List<ClaudeEvent>.output() = filterIsInstance<ClaudeEvent.LiveUsage>().map { it.outputTokens }

    @Test
    fun `the context lumo reports answers the host, and before any report it is an error`() {
        assertFalse(context().success)

        update("""{"sessionUpdate":"usage_update","used":32000,"size":128000}""")
        val payload = checkNotNull(context().payload)
        assertEquals(32_000, (payload["totalTokens"] as JsonPrimitive).int)
        assertEquals(128_000, (payload["maxTokens"] as JsonPrimitive).int)
        assertEquals(25.0, (payload["percentage"] as JsonPrimitive).double)
    }

    @Test
    fun `a malformed report changes nothing`() {
        update("""{"sessionUpdate":"usage_update","used":10,"size":100}""")
        update("""{"sessionUpdate":"usage_update","used":"many","size":0}""")
        update("""{"sessionUpdate":"usage_update","used":-4,"size":100}""")
        assertEquals(10.0, (context().payload!!["percentage"] as JsonPrimitive).double)
    }

    @Test
    fun `output is estimated from the text of each message as it closes`() {
        chunk("message", "a".repeat(40))
        chunk("message", "b".repeat(41))
        assertEquals(listOf(21), events(bridge.fromAgent(reply(3, "{}"))).output() + tool().output())
    }

    private fun tool() = update("""{"sessionUpdate":"tool_call","toolCallId":"c1","kind":"execute","rawInput":{"command":"ls"}}""")

    @Test
    fun `reasoning grows in steps and survives into the answer it precedes`() {
        assertTrue(chunk("thought", "t".repeat(40)).reasoning().isEmpty())
        assertEquals(listOf(25), chunk("thought", "t".repeat(60)).reasoning())
        assertEquals(listOf(25), chunk("message", "answer").reasoning())
    }

    @Test
    fun `the next turn starts its reasoning from zero`() {
        bridge.fromHost(ControlProtocol.userMessage("hi"))
        chunk("thought", "t".repeat(200))
        bridge.fromAgent(reply(3, """{"stopReason":"end_turn"}"""))
        assertTrue(chunk("message", "again").reasoning().isEmpty())
    }
}

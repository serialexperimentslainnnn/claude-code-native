package dev.lain.claudejb.model.protocol.acp

import dev.lain.claudejb.model.protocol.ClaudeEvent
import dev.lain.claudejb.model.protocol.ClaudeJson
import dev.lain.claudejb.model.protocol.control.ControlProtocol
import dev.lain.claudejb.model.protocol.parse.ProtocolParser
import dev.lain.claudejb.model.protocol.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AcpBridgeConversationTest {

    private val launch = AcpLaunch(
        cwd = "/work",
        mcpServers = ClaudeJson.parseToJsonElement("""[{"name":"code","command":"java"}]""").jsonArray,
        resumeId = null,
        mode = "ask",
        model = null,
        prelude = "",
        account = "",
        clientVersion = "6.5.0",
        ownServers = setOf("code"),
    )

    private val ended = """{"stopReason":"end_turn"}"""

    private fun obj(line: String): JsonObject = ClaudeJson.parseToJsonElement(line).jsonObject

    private fun events(out: AcpBridge.Out): List<ClaudeEvent> = out.host.flatMap(ProtocolParser::parse)

    private fun reply(id: Int, result: String) = """{"jsonrpc":"2.0","id":$id,"result":$result}"""

    private fun update(body: String) =
        """{"jsonrpc":"2.0","method":"session/update","params":{"sessionId":"s1","update":$body}}"""

    private fun texts(out: AcpBridge.Out): List<String?> =
        ((obj(out.agent.single())["params"] as JsonObject)["prompt"] as JsonArray).map { (it as JsonObject).str("text") }

    private fun answer(out: AcpBridge.Out): ClaudeEvent.ControlResult =
        events(out).filterIsInstance<ClaudeEvent.ControlResult>().single()

    private fun ready(bridge: AcpBridge = AcpBridge(launch)): AcpBridge {
        bridge.open()
        bridge.fromAgent(reply(1, """{"agentInfo":{"version":"0.6.6"}}"""))
        bridge.fromAgent(reply(2, """{"sessionId":"s1"}"""))
        return bridge
    }

    @Test
    fun `what the host answered to a denied call reaches lumo with the next message, once`() {
        val bridge = ready()
        bridge.fromHost(ControlProtocol.userMessage("one"))
        val ask =
            """{"jsonrpc":"2.0","id":9,"method":"session/request_permission","params":{"toolCall":{"toolCallId":"c1","kind":"execute","title":"make","rawInput":{"command":"make"}},"options":[{"optionId":"deny","kind":"reject_once"}]}}"""
        val asked = events(bridge.fromAgent(ask)).filterIsInstance<ClaudeEvent.PermissionRequest>().single()
        val reason = "Denied by the IDE's security guard: it reads a key."
        bridge.fromHost(ControlProtocol.permissionDeny(asked.requestId, reason))
        bridge.fromHost(ControlProtocol.userMessage("why"))
        val second = texts(bridge.fromAgent(reply(3, ended)))
        assertEquals("why", second.first())
        assertTrue(second.last().orEmpty().contains("- Bash: $reason"), second.toString())
        bridge.fromHost(ControlProtocol.userMessage("again"))
        assertEquals(listOf("again"), texts(bridge.fromAgent(reply(4, ended))))
    }

    @Test
    fun `a message sent while lumo is working waits its turn, and the turn ends once`() {
        val bridge = ready()
        assertEquals(listOf("one"), texts(bridge.fromHost(ControlProtocol.userMessage("one"))))
        assertTrue(bridge.fromHost(ControlProtocol.userMessage("two")).agent.isEmpty())
        val first = bridge.fromAgent(reply(3, ended))
        assertEquals(listOf("two"), texts(first))
        assertTrue(events(first).none { it is ClaudeEvent.Result })
        assertEquals(1, events(bridge.fromAgent(reply(4, ended))).count { it is ClaudeEvent.Result })
    }

    @Test
    fun `an interrupt drops what was waiting and says how many`() {
        val bridge = ready()
        bridge.fromHost(ControlProtocol.userMessage("one"))
        bridge.fromHost(ControlProtocol.userMessage("two"))
        val out = bridge.fromHost(ControlProtocol.interruptRequest("req_1"))
        assertEquals("session/cancel", obj(out.agent.first()).str("method"))
        val said = events(out).filterIsInstance<ClaudeEvent.LocalCommandOutput>().map { it.content }
        assertEquals(listOf(AcpAnswers.unsent(1)), said)
        val after = bridge.fromAgent(reply(3, """{"stopReason":"cancelled"}"""))
        assertTrue(after.agent.isEmpty())
        assertEquals(1, events(after).count { it is ClaudeEvent.Result })
    }

    @Test
    fun `a slash command goes alone, so lumo still reads it as a command`() {
        val bridge = ready(AcpBridge(launch.copy(prelude = "PRELUDE")))
        assertEquals(listOf("/compact"), texts(bridge.fromHost(ControlProtocol.userMessage("/compact"))))
    }

    @Test
    fun `a rename goes to lumo as its own command and stays out of the chat`() {
        val bridge = ready()
        val asked = bridge.fromHost(ControlProtocol.renameSessionRequest("req_2", "Release notes"))
        assertEquals(listOf("/rename Release notes"), texts(asked))
        assertTrue(answer(asked).success)
        val chunk = """{"sessionUpdate":"agent_message_chunk","content":{"type":"text","text":"Renamed."}}"""
        assertTrue(bridge.fromAgent(update(chunk)).host.isEmpty())
        val named = events(bridge.fromAgent(update("""{"sessionUpdate":"session_info_update","title":"Release notes"}""")))
        assertEquals("Release notes", named.filterIsInstance<ClaudeEvent.SessionRecalled>().single().info.title)
        assertTrue(bridge.fromAgent(reply(3, ended)).host.isEmpty())
    }

    @Test
    fun `the MCP panel and the version dialog get an answer`() {
        val bridge = ready()
        val servers = checkNotNull(answer(bridge.fromHost(ControlProtocol.of("req_3", "mcp_status"))).payload)
        assertEquals("code", ((servers["mcpServers"] as JsonArray).single() as JsonObject).str("name"))
        val version = answer(bridge.fromHost(ControlProtocol.of("req_4", "get_binary_version"))).payload
        assertEquals("0.6.6", version?.str("version"))
    }

    @Test
    fun `a loaded conversation is handed to the chat once, with the plugin's own calls named`() {
        val bridge = AcpBridge(launch.copy(resumeId = "s1"))
        bridge.open()
        bridge.fromAgent(reply(1, "{}"))
        val history = listOf(
            """{"sessionUpdate":"user_message_chunk","content":{"type":"text","text":"hi\n\n<plugin-context>\nRULES\n</plugin-context>"}}""",
            """{"sessionUpdate":"agent_message_chunk","content":{"type":"text","text":"hello"}}""",
            """{"sessionUpdate":"tool_call","toolCallId":"history-0","title":"code: run {\"tool\":\"read_file\",\"args\":{\"path\":\"a.kt\"}}","status":"completed","content":[{"type":"content","content":{"type":"text","text":"ok"}}]}""",
        )
        assertTrue(history.all { bridge.fromAgent(update(it)).host.isEmpty() })
        val recalled = events(bridge.fromAgent(reply(2, "{}"))).filterIsInstance<ClaudeEvent.SessionRecalled>().single().info
        assertEquals(listOf("user" to "hi", "assistant" to "hello"), recalled.lines.take(2).map { it.role to it.text })
        val call = recalled.lines.last()
        assertEquals("mcp__code__run", call.name)
        assertEquals("read_file", call.input.str("tool"))
        assertEquals("ok", call.output)
    }

    @Test
    fun `the earlier lumo conversations of the project are listed on request`() {
        val bridge = ready()
        val asked = obj(bridge.fromHost(ControlProtocol.of("req_5", "list_sessions")).agent.single())
        assertEquals("session/list", asked.str("method"))
        assertEquals("/work", (asked["params"] as JsonObject).str("cwd"))
        val listed = checkNotNull(answer(bridge.fromAgent(reply(3, """{"sessions":[{"sessionId":"s0","title":"Old"}]}"""))).payload)
        assertEquals("s0", ((listed["sessions"] as JsonArray).single() as JsonObject).str("sessionId"))
    }
}

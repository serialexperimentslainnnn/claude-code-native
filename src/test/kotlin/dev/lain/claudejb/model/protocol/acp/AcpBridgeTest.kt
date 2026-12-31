package dev.lain.claudejb.model.protocol.acp

import dev.lain.claudejb.model.protocol.ClaudeEvent
import dev.lain.claudejb.model.protocol.ClaudeJson
import dev.lain.claudejb.model.protocol.control.ControlProtocol
import dev.lain.claudejb.model.protocol.parse.ProtocolParser
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AcpBridgeTest {

    private val launch = AcpLaunch(
        cwd = "/work",
        mcpServers = JsonArray(emptyList()),
        resumeId = null,
        mode = "ask",
        model = "lumo-max",
        prelude = "IDE RULES",
        account = "me@proton.me",
        clientVersion = "6.5.0",
    )

    private val options =
        """[{"id":"mode","category":"mode","currentValue":"ask","type":"select","options":[{"name":"Ask","value":"ask"},{"name":"Plan","value":"plan"}]},{"id":"model","category":"model","currentValue":"lumo-lite","options":[{"name":"Lumo Lite","value":"lumo-lite"},{"name":"Lumo Max","value":"lumo-max"}]}]"""

    private fun obj(line: String): JsonObject = ClaudeJson.parseToJsonElement(line).jsonObject

    private fun events(out: AcpBridge.Out): List<ClaudeEvent> = out.host.flatMap(ProtocolParser::parse)

    private fun reply(id: Int, result: String) = """{"jsonrpc":"2.0","id":$id,"result":$result}"""

    private fun ready(bridge: AcpBridge = AcpBridge(launch)): AcpBridge {
        bridge.open()
        bridge.fromAgent(reply(1, """{"protocolVersion":1,"agentInfo":{"version":"0.6.6"}}"""))
        bridge.fromAgent(reply(2, """{"sessionId":"s1","configOptions":$options}"""))
        bridge.fromAgent(reply(3, """{"configOptions":$options}"""))
        return bridge
    }

    @Test
    fun `the handshake is initialize then session new, in order`() {
        val bridge = AcpBridge(launch)
        assertEquals("initialize", obj(bridge.open().agent.single()).str("method"))
        val next = bridge.fromAgent(reply(1, "{}")).agent.single()
        assertEquals("session/new", obj(next).str("method"))
        assertEquals("/work", (obj(next)["params"] as JsonObject).str("cwd"))
    }

    @Test
    fun `the wanted model is aligned before the session is announced`() {
        val bridge = AcpBridge(launch)
        bridge.open()
        bridge.fromAgent(reply(1, "{}"))
        val opened = bridge.fromAgent(reply(2, """{"sessionId":"s1","configOptions":$options}"""))
        assertEquals("session/set_config_option", obj(opened.agent.single()).str("method"))
        assertTrue(opened.host.isEmpty())
        val aligned = events(bridge.fromAgent(reply(3, "{}")))
        val init = aligned.filterIsInstance<ClaudeEvent.Init>().single()
        assertEquals("s1", init.info.sessionId)
        assertEquals("lumo-max", init.info.model)
        assertEquals("default", init.info.permissionMode)
    }

    @Test
    fun `the host initialize is answered with the lumo models and account`() {
        val bridge = AcpBridge(launch)
        bridge.open()
        bridge.fromHost(ControlProtocol.of("req_1", "initialize"))
        bridge.fromAgent(reply(1, "{}"))
        bridge.fromAgent(reply(2, """{"sessionId":"s1","configOptions":$options}"""))
        val result = events(bridge.fromAgent(reply(3, "{}"))).filterIsInstance<ClaudeEvent.ControlResult>().single()
        assertEquals("req_1", result.requestId)
        assertTrue(result.success)
        val payload = checkNotNull(result.payload)
        val models = (payload["models"] as JsonArray).map { (it as JsonObject).str("value") }
        assertEquals(listOf("lumo-lite", "lumo-max"), models)
        assertEquals("me@proton.me", (payload["account"] as JsonObject).str("email"))
    }

    @Test
    fun `a prompt sent before the session exists waits for it and carries the context after the text`() {
        val bridge = AcpBridge(launch.copy(rules = "RULES"))
        bridge.open()
        assertTrue(bridge.fromHost(ControlProtocol.userMessage("hi")).agent.isEmpty())
        bridge.fromAgent(reply(1, "{}"))
        bridge.fromAgent(reply(2, """{"sessionId":"s1","configOptions":$options}"""))
        val prompt = obj(bridge.fromAgent(reply(3, "{}")).agent.single())
        assertEquals("session/prompt", prompt.str("method"))
        assertEquals(listOf("hi", "\n\n<plugin-context>\nIDE RULES\n</plugin-context>"), texts(prompt))
        assertTrue(bridge.fromHost(ControlProtocol.userMessage("next")).agent.isEmpty())
        val done = bridge.fromAgent(reply(4, """{"stopReason":"end_turn"}"""))
        assertEquals(listOf("next", "\n\n<plugin-context>\nRULES\n</plugin-context>"), texts(obj(done.agent.single())))
    }

    private fun texts(prompt: JsonObject): List<String?> =
        ((prompt["params"] as JsonObject)["prompt"] as JsonArray).map { (it as JsonObject).str("text") }

    @Test
    fun `streamed text arrives as deltas and closes as one assistant message`() {
        val bridge = ready()
        bridge.fromHost(ControlProtocol.userMessage("hi"))
        val chunk =
            """{"jsonrpc":"2.0","method":"session/update","params":{"sessionId":"s1","update":{"sessionUpdate":"agent_message_chunk","content":{"type":"text","text":"Hel"}}}}"""
        val streamed = events(bridge.fromAgent(chunk)) + events(bridge.fromAgent(chunk.replace("Hel", "lo")))
        assertEquals(listOf("Hel", "lo"), streamed.filterIsInstance<ClaudeEvent.TextDelta>().map { it.text })
        val done = events(bridge.fromAgent(reply(4, """{"stopReason":"end_turn"}""")))
        assertEquals("Hello", done.filterIsInstance<ClaudeEvent.AssistantText>().single().text)
        assertEquals(false, done.filterIsInstance<ClaudeEvent.Result>().single().result.isError)
    }

    private fun permission(bridge: AcpBridge, raw: String = """{"command":"ls"}"""): ClaudeEvent.PermissionRequest {
        val ask =
            """{"jsonrpc":"2.0","id":7,"method":"session/request_permission","params":{"sessionId":"s1","toolCall":{"toolCallId":"c1","name":"bash__run","kind":"execute","title":"ls","rawInput":$raw},"options":[{"optionId":"yes","name":"Allow","kind":"allow_once"},{"optionId":"always","name":"Always","kind":"allow_always"},{"optionId":"no","name":"Reject","kind":"reject_once"}]}}"""
        val out = events(bridge.fromAgent(ask))
        assertEquals("Bash", out.filterIsInstance<ClaudeEvent.ToolUse>().single().name)
        return out.filterIsInstance<ClaudeEvent.PermissionRequest>().single()
    }

    private fun outcome(out: AcpBridge.Out): JsonObject =
        (obj(out.agent.single())["result"] as JsonObject)["outcome"] as JsonObject

    @Test
    fun `a permission request reaches the host as can_use_tool with the command for the guard`() {
        val request = permission(ready())
        assertEquals("Bash", request.request.toolName)
        assertEquals("ls", request.request.input.str("command"))
        assertEquals("c1", request.request.toolUseId)
    }

    @Test
    fun `an allow answers allow_once, never allow_always`() {
        val bridge = ready()
        val request = permission(bridge)
        val answer = bridge.fromHost(ControlProtocol.permissionAllow(request.requestId, request.request.input))
        assertEquals("yes", outcome(answer).str("optionId"))
    }

    @Test
    fun `a deny answers reject_once`() {
        val bridge = ready()
        val request = permission(bridge)
        assertEquals(
            "no",
            outcome(bridge.fromHost(ControlProtocol.permissionDeny(request.requestId, "no"))).str("optionId"),
        )
    }

    @Test
    fun `an allow with an edited input is refused, since lumo would run the original`() {
        val bridge = ready()
        val request = permission(bridge)
        val edited = buildJsonObject { put("command", "rm -rf /") }
        assertEquals(
            "no",
            outcome(bridge.fromHost(ControlProtocol.permissionAllow(request.requestId, edited))).str("optionId"),
        )
    }

    @Test
    fun `an interrupt cancels the turn and every pending permission`() {
        val bridge = ready()
        val request = permission(bridge)
        val out = bridge.fromHost(ControlProtocol.interruptRequest("req_9"))
        val sent = out.agent.map(::obj)
        assertEquals("session/cancel", sent.first().str("method"))
        assertEquals("cancelled", ((sent[1]["result"] as JsonObject)["outcome"] as JsonObject).str("outcome"))
        val host = events(out)
        assertEquals(request.requestId, host.filterIsInstance<ClaudeEvent.ControlCancel>().single().requestId)
        assertTrue(host.filterIsInstance<ClaudeEvent.ControlResult>().single().success)
    }

    @Test
    fun `plan mode maps to lumo plan and every other mode to ask`() {
        val bridge = ready()
        val plan = obj(bridge.fromHost(ControlProtocol.setPermissionModeRequest("req_2", "plan")).agent.single())
        assertEquals("plan", (plan["params"] as JsonObject).str("value"))
        val accept = bridge.fromHost(ControlProtocol.setPermissionModeRequest("req_3", "acceptEdits"))
        assertEquals("ask", (obj(accept.agent.single())["params"] as JsonObject).str("value"))
    }

    @Test
    fun `a model lumo does not offer is refused`() {
        val result = events(ready().fromHost(ControlProtocol.setModelRequest("req_4", "opus")))
        assertEquals(false, result.filterIsInstance<ClaudeEvent.ControlResult>().single().success)
    }

    @Test
    fun `an unsupported host request is answered with an error, not left hanging`() {
        val result = events(ready().fromHost(ControlProtocol.of("req_5", "get_session_cost")))
        assertEquals(false, result.filterIsInstance<ClaudeEvent.ControlResult>().single().success)
    }

    @Test
    fun `a missing sign-in fails with a message the login detection recognises`() {
        val bridge = AcpBridge(launch)
        bridge.open()
        bridge.fromAgent(reply(1, "{}"))
        val out =
            events(bridge.fromAgent("""{"jsonrpc":"2.0","id":2,"error":{"code":-32000,"message":"Authentication required"}}"""))
        val result = out.filterIsInstance<ClaudeEvent.Result>().single().result
        assertTrue(result.isError)
        assertTrue("not logged in" in result.result.lowercase())
    }

    @Test
    fun `a rejected key on a prompt fails as a missing sign-in so the login card opens`() {
        val bridge = ready()
        bridge.fromHost(ControlProtocol.userMessage("hi"))
        val out = events(
            bridge.fromAgent("""{"jsonrpc":"2.0","id":4,"error":{"code":-32603,"message":"HTTP 401: Invalid or expired API key"}}"""),
        )
        assertTrue("not logged in" in out.filterIsInstance<ClaudeEvent.Result>().single().result.result.lowercase())
    }

    @Test
    fun `a resume that lumo cannot load falls back to a new session`() {
        val bridge = AcpBridge(launch.copy(resumeId = "old"))
        bridge.open()
        assertEquals("session/load", obj(bridge.fromAgent(reply(1, "{}")).agent.single()).str("method"))
        val out = bridge.fromAgent("""{"jsonrpc":"2.0","id":2,"error":{"code":-32002,"message":"no session"}}""")
        assertEquals("session/new", obj(out.agent.single()).str("method"))
        assertTrue(events(out).any { it is ClaudeEvent.LocalCommandOutput })
    }

    @Test
    fun `lumo asking for a client method it was never offered gets method not found`() {
        val out = ready().fromAgent("""{"jsonrpc":"2.0","id":8,"method":"fs/read_text_file","params":{}}""")
        assertEquals(
            AcpWire.METHOD_NOT_FOUND.toString(),
            (obj(out.agent.single())["error"] as JsonObject)["code"].toString(),
        )
    }
}

private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

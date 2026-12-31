package dev.lain.claudejb.model.protocol.acp

import dev.lain.claudejb.model.protocol.ClaudeJson
import dev.lain.claudejb.model.protocol.control.ControlProtocol
import dev.lain.claudejb.model.protocol.intField
import dev.lain.claudejb.model.protocol.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

class AcpBridge(private val launch: AcpLaunch) {

    class Out {
        val agent = ArrayList<String>()
        val host = ArrayList<String>()
    }

    private sealed interface Waiting {
        data object Initialize : Waiting
        data object NewSession : Waiting
        data object LoadSession : Waiting
        data object Prompt : Waiting
        data class Config(val hostRequestId: String?, val configId: String, val value: String) : Waiting
    }

    private val waiting = HashMap<Long, Waiting>()
    private val backlog = ArrayList<String>()
    private val catalog = AcpCatalog()
    private val turn = AcpTurn(launch.cwd)
    private val asks = AcpAsks(turn)
    private val usage = AcpUsage()
    private var nextId = 0L
    private var aligning = 0
    private var sessionId = ""
    private var agentVersion = ""
    private var ready = false
    private var loading = false
    private var hostInit: String? = null
    private var prelude: String? = launch.prelude.takeIf { launch.resumeId == null }
    private var wantedMode = launch.mode

    fun open(): Out = Out().also { call(it, "initialize", AcpWire.initialize(launch.clientVersion), Waiting.Initialize) }

    fun fromHost(line: String): Out = Out().also { out -> parse(line)?.let { host(it, line, out) } }

    fun fromAgent(line: String): Out = Out().also { out -> parse(line)?.let { agent(it, out) } }

    private fun host(msg: JsonObject, line: String, out: Out) {
        when (msg.str("type")) {
            "user" -> if (ready) prompt(msg, out) else backlog += line
            "control_request" -> control(msg.str("request_id") ?: return, msg["request"] as? JsonObject ?: return, out)
            "control_response" -> (msg["response"] as? JsonObject)?.let { if (asks.answer(it, out)) interrupt(out) }
        }
    }

    private fun prompt(msg: JsonObject, out: Out) {
        call(out, "session/prompt", AcpWire.prompt(sessionId, AcpPrompt.blocks(msg, prelude)), Waiting.Prompt)
        prelude = null
    }

    private fun control(id: String, request: JsonObject, out: Out) {
        when (val subtype = request.str("subtype")) {
            "initialize" -> if (ready) out.host += initialized(id) else hostInit = id

            "interrupt" -> {
                interrupt(out)
                out.host += ControlProtocol.success(id)
            }

            "set_model" -> setModel(id, request.str("model"), out)

            "set_permission_mode" -> setMode(id, AcpLaunch.modeFor(request.str("mode").orEmpty()), out)

            "get_context_usage" ->
                out.host += usage.context()?.let { ControlProtocol.success(id, it) } ?: ControlProtocol.error(id, NO_USAGE)

            else -> out.host += ControlProtocol.error(id, "Lumo Code does not support $subtype")
        }
    }

    private fun setModel(id: String, model: String?, out: Out) = when {
        model == null || !ready || !catalog.offers(model) ->
            out.host += ControlProtocol.error(id, "Lumo Code does not offer ${model ?: "that model"}")

        model == catalog.model -> out.host += ControlProtocol.success(id)

        else -> configure(out, id, "model", model)
    }

    private fun setMode(id: String, mode: String, out: Out) {
        val previous = wantedMode
        wantedMode = mode
        if (!ready || mode == previous) out.host += ControlProtocol.success(id) else configure(out, id, "mode", mode)
    }

    private fun configure(out: Out, hostId: String?, configId: String, value: String) =
        call(out, "session/set_config_option", AcpWire.setConfig(sessionId, configId, value), Waiting.Config(hostId, configId, value))

    private fun interrupt(out: Out) {
        if (sessionId.isNotEmpty()) out.agent += AcpWire.notification("session/cancel", AcpWire.session(sessionId))
        asks.cancelAll(out, tellAgent = true)
    }

    private fun agent(msg: JsonObject, out: Out) {
        val method = msg.str("method")
        val id = msg["id"]?.takeUnless { it is JsonNull }
        val params = msg["params"] as? JsonObject
        when {
            method != null && id != null -> agentRequest(id, method, params, out)
            method == "session/update" -> (params?.get("update") as? JsonObject)?.let { update(it, out) }
            method == null && id != null -> response((id as? JsonPrimitive)?.longOrNull ?: return, msg, out)
        }
    }

    private fun update(update: JsonObject, out: Out) {
        when (update.str("sessionUpdate")) {
            "available_commands_update" -> out.host += HostLines.commands(catalog.adoptCommands(update))
            "config_option_update" -> catalog.adoptOptions(update["configOptions"] as? JsonArray)
            "current_mode_update" -> update.str("currentModeId")?.let { catalog.mode = it }
            "usage_update" -> usage.adopt(update)
            else -> if (!loading) turn.update(update, out.host)
        }
    }

    private fun agentRequest(id: JsonElement, method: String, params: JsonObject?, out: Out) {
        if (method == "session/request_permission" && params != null) {
            asks.request(id, params, out)
            return
        }
        out.agent += AcpWire.error(id, AcpWire.METHOD_NOT_FOUND, "Method not found: $method")
    }

    private fun response(key: Long, msg: JsonObject, out: Out) {
        val waited = waiting.remove(key) ?: return
        val error = msg["error"] as? JsonObject
        val result = msg["result"] as? JsonObject ?: JsonObject(emptyMap())
        when (waited) {
            Waiting.Initialize -> if (error != null) fail(error, out) else establish(result, out)
            Waiting.NewSession -> if (error != null) fail(error, out) else opened(result.str("sessionId").orEmpty(), result, out)
            Waiting.LoadSession -> loaded(error, result, out)
            is Waiting.Config -> configured(waited, error, result, out)
            Waiting.Prompt -> finished(error, result, out)
        }
    }

    private fun establish(result: JsonObject, out: Out) {
        agentVersion = (result["agentInfo"] as? JsonObject)?.str("version").orEmpty()
        val resume = launch.resumeId ?: return newSession(out)
        loading = true
        call(out, "session/load", AcpWire.loadSession(resume, launch.cwd, launch.mcpServers), Waiting.LoadSession)
    }

    private fun newSession(out: Out) = call(out, "session/new", AcpWire.newSession(launch.cwd, launch.mcpServers), Waiting.NewSession)

    private fun loaded(error: JsonObject?, result: JsonObject, out: Out) {
        loading = false
        if (error == null) return opened(launch.resumeId.orEmpty(), result, out)
        out.host += HostLines.notice(LOST)
        prelude = launch.prelude
        newSession(out)
    }

    private fun opened(id: String, result: JsonObject, out: Out) {
        sessionId = id
        catalog.adoptOptions(result["configOptions"] as? JsonArray)
        launch.model?.takeIf { catalog.offers(it) && it != catalog.model }?.let { align(out, "model", it) }
        wantedMode.takeIf { catalog.mode.isNotEmpty() && it != catalog.mode }?.let { align(out, "mode", it) }
        if (aligning == 0) becomeReady(out)
    }

    private fun align(out: Out, configId: String, value: String) {
        aligning++
        configure(out, null, configId, value)
    }

    private fun configured(waited: Waiting.Config, error: JsonObject?, result: JsonObject, out: Out) {
        val isModel = waited.configId == "model"
        if (error == null) {
            catalog.adoptOptions(result["configOptions"] as? JsonArray)
            if (isModel) catalog.model = waited.value else catalog.mode = waited.value
        } else if (!isModel) {
            wantedMode = catalog.mode
        }
        val hostId = waited.hostRequestId
        when {
            hostId == null -> if (--aligning == 0) becomeReady(out)
            error == null -> out.host += ControlProtocol.success(hostId)
            else -> out.host += ControlProtocol.error(hostId, message(error))
        }
    }

    private fun becomeReady(out: Out) {
        ready = true
        val mode = AcpLaunch.hostModeFor(catalog.mode.ifEmpty { wantedMode })
        out.host += HostLines.init(sessionId, catalog.model, launch.cwd, mode, "Lumo Code $agentVersion".trim())
        hostInit?.let { out.host += initialized(it) }
        hostInit = null
        val queued = backlog.toList()
        backlog.clear()
        queued.forEach { line -> parse(line)?.let { host(it, line, out) } }
    }

    private fun initialized(id: String): String = ControlProtocol.success(id, catalog.initializeResponse(launch.account))

    private fun finished(error: JsonObject?, result: JsonObject, out: Out) {
        turn.finish(out.host)
        asks.cancelAll(out, tellAgent = false)
        val text = if (error != null) message(error) else STOPS[result.str("stopReason")]
        out.host += HostLines.result(sessionId, text != null, text.orEmpty())
    }

    private fun fail(error: JsonObject, out: Out) {
        val text = message(error)
        hostInit?.let { out.host += ControlProtocol.error(it, text) }
        hostInit = null
        out.host += HostLines.result(sessionId, true, text)
    }

    private fun message(error: JsonObject): String {
        val text = error.str("message").orEmpty()
        val lower = text.lowercase()
        if (error.intField("code") == AcpWire.AUTH_REQUIRED || AUTH_HINTS.any { it in lower }) return NOT_SIGNED_IN
        return text.ifEmpty { "Lumo Code failed" }
    }

    private fun call(out: Out, method: String, params: JsonObject, waited: Waiting) {
        val id = ++nextId
        waiting[id] = waited
        out.agent += AcpWire.request(id, method, params)
    }

    private fun parse(line: String): JsonObject? = runCatching { ClaudeJson.parseToJsonElement(line) }.getOrNull() as? JsonObject

    private companion object {
        const val NOT_SIGNED_IN = "Not logged in to Lumo Code. Sign in with Proton to continue."
        val AUTH_HINTS = listOf("http 401", "unauthorized", "invalid or expired api key", "invalid api key", "not logged in")
        const val NO_USAGE = "Lumo Code has not reported its context yet"
        const val LOST = "That Lumo conversation is no longer available — started a new one."
        val STOPS = mapOf(
            "refusal" to "Lumo declined to continue this turn.",
            "max_tokens" to "Lumo stopped: the reply reached its token limit.",
            "max_turn_requests" to "Lumo stopped: the turn reached its request limit.",
        )
    }
}

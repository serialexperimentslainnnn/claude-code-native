package dev.lain.claudejb.model.protocol.acp

import dev.lain.claudejb.model.protocol.ClaudeJson
import dev.lain.claudejb.model.protocol.control.ControlProtocol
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

    private val calls = AcpCalls()
    private val catalog = AcpCatalog()
    private val turn = AcpTurn(launch.cwd, launch.ownServers)
    private val prompts = AcpPrompts(launch)
    private val asks = AcpAsks(turn, prompts::denied)
    private val usage = AcpUsage()
    private val replay = AcpReplay(launch.ownServers)
    private var aligning = 0
    private var sessionId = ""
    private var agentVersion = ""
    private var ready = false
    private var loading = false
    private var hostInit: String? = null
    private var wantedMode = launch.mode

    fun open(): Out = Out().also { calls.ask(it, "initialize", AcpWire.initialize(launch.clientVersion), ::establish) }

    fun fromHost(line: String): Out = Out().also { out -> parse(line)?.let { host(it, out) } }

    fun fromAgent(line: String): Out = Out().also { out -> parse(line)?.let { agent(it, out) } }

    private fun host(msg: JsonObject, out: Out) {
        when (msg.str("type")) {
            "user" -> {
                prompts.message(msg)
                pump(out)
            }

            "control_request" -> control(msg.str("request_id") ?: return, msg["request"] as? JsonObject ?: return, out)

            "control_response" -> (msg["response"] as? JsonObject)?.let { if (asks.answer(it, out)) interrupt(out) }
        }
    }

    private fun pump(out: Out) {
        if (!ready) return
        prompts.next()?.let { calls.ask(out, "session/prompt", AcpWire.prompt(sessionId, it), ::finished) }
    }

    private fun control(id: String, request: JsonObject, out: Out) {
        when (val subtype = request.str("subtype")) {
            "initialize" -> if (ready) out.host += initialized(id) else hostInit = id

            "interrupt" -> interrupt(out).also { out.host += ControlProtocol.success(id) }

            "set_model" -> setModel(id, request.str("model"), out)

            "set_permission_mode" -> setMode(id, AcpLaunch.modeFor(request.str("mode").orEmpty()), out)

            "rename_session" -> {
                request.str("title")?.let(prompts::rename)
                pump(out)
                out.host += ControlProtocol.success(id)
            }

            "list_sessions" -> calls.ask(out, "session/list", AcpWire.listSessions(launch.cwd)) { reply, then ->
                then.host += answered(id, reply.error, reply.result)
            }

            else -> out.host += answer(id, subtype)
        }
    }

    private fun answer(id: String, subtype: String?): String = when (subtype) {
        "get_context_usage" -> usage.context()?.let { ControlProtocol.success(id, it) } ?: ControlProtocol.error(id, AcpAnswers.NO_USAGE)
        "mcp_status" -> ControlProtocol.success(id, AcpAnswers.servers(launch.mcpServers))
        "get_binary_version" -> ControlProtocol.success(id, AcpAnswers.version(agentVersion))
        else -> ControlProtocol.error(id, "Lumo Code does not support $subtype")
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
        calls.ask(out, "session/set_config_option", AcpWire.setConfig(sessionId, configId, value)) { reply, then ->
            adopt(configId, value, reply)
            if (hostId != null) {
                then.host += answered(hostId, reply.error)
            } else if (--aligning == 0) {
                becomeReady(then)
            }
        }

    private fun adopt(configId: String, value: String, reply: AcpReply) {
        val isModel = configId == "model"
        if (reply.error == null) {
            catalog.adoptOptions(reply.result["configOptions"] as? JsonArray)
            if (isModel) catalog.model = value else catalog.mode = value
        } else if (!isModel) {
            wantedMode = catalog.mode
        }
    }

    private fun interrupt(out: Out) {
        if (sessionId.isNotEmpty()) out.agent += AcpWire.notification("session/cancel", AcpWire.session(sessionId))
        asks.cancelAll(out, tellAgent = true)
        if (prompts.waiting == 0) return
        out.host += HostLines.notice(AcpAnswers.unsent(prompts.waiting))
        prompts.dropMessages()
    }

    private fun agent(msg: JsonObject, out: Out) {
        val method = msg.str("method")
        val id = msg["id"]?.takeUnless { it is JsonNull }
        val params = msg["params"] as? JsonObject
        when {
            method != null && id != null -> agentRequest(id, method, params, out)
            method == "session/update" -> (params?.get("update") as? JsonObject)?.let { update(it, out) }
            method == null && id != null -> calls.settle((id as? JsonPrimitive)?.longOrNull ?: return, msg, out)
        }
    }

    private fun update(update: JsonObject, out: Out) {
        when (update.str("sessionUpdate")) {
            "available_commands_update" -> out.host += HostLines.commands(catalog.adoptCommands(update))
            "config_option_update" -> catalog.adoptOptions(update["configOptions"] as? JsonArray)
            "current_mode_update" -> update.str("currentModeId")?.let { catalog.mode = it }
            "usage_update" -> usage.adopt(update)
            else -> conversation(update, out)
        }
    }

    private fun conversation(update: JsonObject, out: Out) = when {
        loading -> replay.update(update)

        update.str("sessionUpdate") == "session_info_update" ->
            update.str("title")?.let { out.host += HostLines.recalled(it, emptyList()) }

        !prompts.renaming -> turn.update(update, out.host)

        else -> Unit
    }

    private fun agentRequest(id: JsonElement, method: String, params: JsonObject?, out: Out) {
        if (method == "session/request_permission" && params != null) {
            asks.request(id, params, out)
            return
        }
        out.agent += AcpWire.error(id, AcpWire.METHOD_NOT_FOUND, "Method not found: $method")
    }

    private fun answered(hostId: String, error: JsonObject?, payload: JsonObject? = null): String =
        if (error == null) ControlProtocol.success(hostId, payload) else ControlProtocol.error(hostId, AcpAnswers.failure(error))

    private fun establish(reply: AcpReply, out: Out) {
        if (reply.error != null) return fail(reply.error, out)
        agentVersion = (reply.result["agentInfo"] as? JsonObject)?.str("version").orEmpty()
        val resume = launch.resumeId ?: return newSession(out)
        loading = true
        calls.ask(out, "session/load", AcpWire.loadSession(resume, launch.cwd, launch.mcpServers), ::loaded)
    }

    private fun newSession(out: Out) =
        calls.ask(out, "session/new", AcpWire.newSession(launch.cwd, launch.mcpServers)) { reply, then ->
            if (reply.error != null) fail(reply.error, then) else opened(reply.result.str("sessionId").orEmpty(), reply.result, then)
        }

    private fun loaded(reply: AcpReply, out: Out) {
        loading = false
        if (reply.error == null) {
            replay.recalled()?.let { out.host += it }
            return opened(launch.resumeId.orEmpty(), reply.result, out)
        }
        out.host += HostLines.notice(AcpAnswers.LOST)
        prompts.startAfresh()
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

    private fun becomeReady(out: Out) {
        ready = true
        val mode = AcpLaunch.hostModeFor(catalog.mode.ifEmpty { wantedMode })
        out.host += HostLines.init(sessionId, catalog.model, launch.cwd, mode, "Lumo Code $agentVersion".trim())
        hostInit?.let { out.host += initialized(it) }
        hostInit = null
        pump(out)
    }

    private fun initialized(id: String): String = ControlProtocol.success(id, catalog.initializeResponse(launch.account))

    private fun finished(reply: AcpReply, out: Out) {
        val renamed = prompts.renaming
        prompts.settle()
        if (!renamed) endTurn(reply.error?.let(AcpAnswers::failure) ?: AcpAnswers.stopped(reply.result), out)
        pump(out)
    }

    private fun endTurn(failure: String?, out: Out) {
        turn.finish(out.host)
        asks.cancelAll(out, tellAgent = false)
        if (prompts.waiting == 0) {
            out.host += HostLines.result(sessionId, failure != null, failure.orEmpty())
        } else {
            failure?.let { out.host += HostLines.notice(it) }
        }
    }

    private fun fail(error: JsonObject, out: Out) {
        val text = AcpAnswers.failure(error)
        hostInit?.let { out.host += ControlProtocol.error(it, text) }
        hostInit = null
        out.host += HostLines.result(sessionId, true, text)
    }

    private fun parse(line: String): JsonObject? = runCatching { ClaudeJson.parseToJsonElement(line) }.getOrNull() as? JsonObject
}

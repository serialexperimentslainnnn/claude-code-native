package dev.lain.claudejb.model.protocol.acp

import dev.lain.claudejb.model.protocol.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

class AcpAsks(private val turn: AcpTurn, private val denied: (String) -> Unit) {

    private class Ask(val agentId: JsonElement, val options: JsonArray, val input: JsonObject, val tool: String)

    private val open = LinkedHashMap<String, Ask>()
    private var issued = 0

    fun request(agentId: JsonElement, params: JsonObject, out: AcpBridge.Out) {
        val toolCall = params["toolCall"] as? JsonObject ?: JsonObject(emptyMap())
        val hostId = "acp_${++issued}"
        val toolUseId = turn.announce(toolCall, out.host) ?: hostId
        val mapped = turn.mapped(toolUseId, unannounced = toolCall)
        val tool = listOfNotNull(mapped.name, mapped.input.str("tool")).joinToString(" ")
        open[hostId] = Ask(agentId, params["options"] as? JsonArray ?: JsonArray(emptyList()), mapped.input, tool)
        out.host += HostLines.canUseTool(hostId, mapped, toolCall.str("title"), toolUseId)
    }

    fun answer(response: JsonObject, out: AcpBridge.Out): Boolean {
        val ask = open.remove(response.str("request_id") ?: return false) ?: return false
        val payload = response["response"] as? JsonObject
        val behavior = payload?.str("behavior")?.takeIf { response.str("subtype") == "success" }
        val option = when {
            behavior == "allow" && unchanged(payload["updatedInput"], ask.input) ->
                option(ask.options, "allow_once")

            behavior == "cancelled" -> null

            else -> option(ask.options, "reject_once") ?: option(ask.options, "reject_always")
        }
        if (behavior == "deny") payload.str("message")?.takeIf { it.isNotBlank() }?.let { denied("${ask.tool}: $it") }
        out.agent += AcpWire.result(ask.agentId, option?.let(AcpWire::selected) ?: AcpWire.cancelled())
        return (payload?.get("interrupt") as? JsonPrimitive)?.booleanOrNull == true
    }

    fun cancelAll(out: AcpBridge.Out, tellAgent: Boolean) {
        open.forEach { (hostId, ask) ->
            if (tellAgent) out.agent += AcpWire.result(ask.agentId, AcpWire.cancelled())
            out.host += HostLines.cancel(hostId)
        }
        open.clear()
    }

    private fun unchanged(updated: JsonElement?, sent: JsonObject): Boolean =
        updated == null || updated is JsonNull || updated == sent

    private fun option(options: JsonArray, kind: String): String? =
        options.filterIsInstance<JsonObject>().firstOrNull { it.str("kind") == kind }?.str("optionId")
}

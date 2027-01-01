package dev.lain.claudejb.model.protocol.acp

import dev.lain.claudejb.model.protocol.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

class AcpTurn(private val cwd: String, private val own: Set<String> = emptySet()) {

    private val text = StringBuilder()
    private val thought = StringBuilder()
    private var open = false
    private val calls = HashMap<String, JsonObject>()
    private val announced = HashSet<String>()
    private val finished = HashSet<String>()
    private val settled = ArrayList<String>()
    private val estimate = AcpEstimate()
    private var plans = 0

    fun update(update: JsonObject, out: MutableList<String>) {
        when (update.str("sessionUpdate")) {
            "agent_message_chunk" -> chunk(update, thinking = false, out)
            "agent_thought_chunk" -> chunk(update, thinking = true, out)
            "tool_call", "tool_call_update" -> call(update, out)
            "plan" -> plan(update, out)
        }
    }

    fun mapped(toolCallId: String, unannounced: JsonObject = JsonObject(emptyMap())): AcpTools.Mapped =
        AcpTools.map(calls[toolCallId] ?: unannounced, cwd, own)

    fun announce(toolCall: JsonObject, out: MutableList<String>, patient: Boolean = false): String? {
        val id = toolCall.str("toolCallId") ?: return null
        flush(out)
        merge(id, toolCall)
        if (patient && awaitsInput(calls.getValue(id))) return id
        if (announced.add(id)) mapped(id).let { out += HostLines.toolUse(id, it.name, it.input) }
        return id
    }

    private fun awaitsInput(call: JsonObject): Boolean =
        AcpOwn.awaitsInput(call.str("title"), call["rawInput"] as? JsonObject ?: JsonObject(emptyMap()), own)

    fun finish(out: MutableList<String>) {
        flush(out)
        estimate.reset()
    }

    fun flush(out: MutableList<String>) {
        if (!open) return
        out += HostLines.outputUsage(AcpEstimate.tokens(thought.length + text.length))
        out += HostLines.blockStop()
        if (thought.isNotEmpty()) out += HostLines.assistantThinking(thought.toString())
        if (text.isNotEmpty()) out += HostLines.assistantText(text.toString())
        thought.setLength(0)
        text.setLength(0)
        open = false
    }

    private fun chunk(update: JsonObject, thinking: Boolean, out: MutableList<String>) {
        val content = update["content"] as? JsonObject ?: return
        if (content.str("type") != "text") return
        val piece = content.str("text")?.takeIf { it.isNotEmpty() } ?: return
        if (isNoteOnOurs(piece)) return
        settled.clear()
        if (if (thinking) text.isNotEmpty() else thought.isNotEmpty()) flush(out)
        if (!open) {
            out += HostLines.messageStart()
            estimate.report(out)
            open = true
        }
        if (thinking) {
            thought.append(piece)
            out += HostLines.thinkingDelta(piece)
            estimate.thought(piece, out)
        } else {
            text.append(piece)
            out += HostLines.textDelta(piece)
        }
    }

    private fun isNoteOnOurs(piece: String): Boolean =
        settled.isNotEmpty() && settled.all(AcpOwn::isOwn) && AcpOwn.isNote(piece)

    private fun call(update: JsonObject, out: MutableList<String>) {
        val status = update.str("status")
        val over = status == "completed" || status == "failed"
        val id = announce(update, out, patient = !over) ?: return
        if (!over || !finished.add(id)) return
        val name = mapped(id).name
        settled += name
        val text = resultText(update).let { if (AcpOwn.isOwn(name)) AcpOwn.withoutNote(it) else AcpOwn.unfenced(it) }
        out += HostLines.toolResult(id, text, status == "failed")
    }

    private fun merge(id: String, update: JsonObject) {
        val fresh = update.filterValues { it !is JsonNull }
        calls[id] = JsonObject(calls[id].orEmpty() + fresh)
    }

    private fun resultText(update: JsonObject): String {
        val parts = (update["content"] as? JsonArray).orEmpty().mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            when (obj.str("type")) {
                "content" -> (obj["content"] as? JsonObject)?.str("text")
                "diff" -> obj.str("path")?.let { "Edited $it" }
                else -> null
            }
        }
        if (parts.isNotEmpty()) return parts.joinToString("\n")
        return when (val raw = update["rawOutput"]) {
            null, is JsonNull -> ""
            is JsonPrimitive -> raw.plain()
            is JsonObject -> raw.str("output") ?: raw.str("stdout") ?: raw.toString()
            else -> raw.toString()
        }
    }

    private fun JsonPrimitive.plain(): String = if (isString) content else toString()

    private fun plan(update: JsonObject, out: MutableList<String>) {
        val entries = (update["entries"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
        flush(out)
        val id = "acp_plan_${++plans}"
        val input = buildJsonObject {
            putJsonArray("todos") {
                entries.forEach { e ->
                    addJsonObject {
                        put("content", e.str("content").orEmpty())
                        put("status", e.str("status") ?: "pending")
                        put("activeForm", e.str("content").orEmpty())
                    }
                }
            }
        }
        out += HostLines.toolUse(id, "TodoWrite", input)
        out += HostLines.toolResult(id, "Plan updated", false)
    }
}

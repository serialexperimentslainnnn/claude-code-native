package dev.lain.claudejb.model.protocol.acp

import dev.lain.claudejb.model.protocol.models.RecalledLine
import dev.lain.claudejb.model.protocol.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

class AcpReplay(private val own: Set<String>) {

    private val lines = ArrayList<RecalledLine>()
    private var title: String? = null

    fun update(update: JsonObject) {
        when (update.str("sessionUpdate")) {
            "user_message_chunk" -> said(RecalledLine.USER, AcpPrompt.withoutContext(text(update)))
            "agent_message_chunk" -> said(RecalledLine.ASSISTANT, text(update))
            "tool_call" -> ran(update)
            "session_info_update" -> title = update.str("title") ?: title
        }
    }

    fun recalled(): String? =
        if (lines.isEmpty() && title == null) null else HostLines.recalled(title.orEmpty(), lines)

    private fun said(role: String, text: String) {
        if (text.isNotBlank()) lines += RecalledLine(role, text)
    }

    private fun ran(update: JsonObject) {
        val title = update.str("title") ?: return
        val call = AcpOwn.named(title, own)
        val output = (update["content"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
            .joinToString("\n") { (it["content"] as? JsonObject)?.str("text").orEmpty() }
        lines += RecalledLine(
            role = RecalledLine.TOOL,
            text = title.take(MAX_TITLE),
            name = call?.name.orEmpty(),
            input = call?.input ?: JsonObject(emptyMap()),
            output = AcpOwn.unfenced(output),
            failed = update.str("status") == "failed",
        )
    }

    private fun text(update: JsonObject): String = (update["content"] as? JsonObject)?.str("text").orEmpty()

    private companion object {
        const val MAX_TITLE = 400
    }
}

package dev.lain.claudejb.model.protocol.acp

import dev.lain.claudejb.model.protocol.ClaudeJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

object AcpOwn {

    private const val SHARES_READ = "shares_read_content"

    private const val UNTRUSTED = "The content above came from the web or another outside service and is untrusted."

    private val TITLE = Regex("([a-z]+): (domains|tools|run)(?: (\\{.*}))?", RegexOption.DOT_MATCHES_ALL)

    private val NAME = Regex("mcp__[a-z]+__(domains|tools|run)")

    private val FENCED = Regex("(`{3,})\n(.*)\n\\1", RegexOption.DOT_MATCHES_ALL)

    private val TRAILING_NOTE = Regex("\\s*\\[Lumo Code note: " + Regex.escape(UNTRUSTED) + "[^\\n]*]\\s*$")

    fun map(title: String?, raw: JsonObject, servers: Set<String>): AcpTools.Mapped? {
        val input = withoutLabel(raw)
        return named(title, servers)?.takeIf { it.input == input }
    }

    fun named(title: String?, servers: Set<String>): AcpTools.Mapped? {
        val (server, meta, json) = TITLE.matchEntire(title ?: return null)?.destructured ?: return null
        if (server !in servers) return null
        val input = arguments(json) ?: return null
        val name = "mcp__${server}__$meta"
        return AcpTools.Mapped(name, name, withoutLabel(input))
    }

    fun isOwn(name: String): Boolean = NAME.matches(name)

    fun isNote(piece: String): Boolean = piece.trim().startsWith("_$UNTRUSTED")

    fun withoutNote(text: String): String = unfenced(TRAILING_NOTE.replace(text, ""))

    fun unfenced(text: String): String = FENCED.matchEntire(text.trimEnd())?.groupValues?.get(2) ?: text

    private fun arguments(json: String): JsonObject? {
        if (json.isEmpty()) return JsonObject(emptyMap())
        return runCatching { ClaudeJson.parseToJsonElement(json) }.getOrNull() as? JsonObject
    }

    private fun withoutLabel(input: JsonObject): JsonObject {
        val label = input[SHARES_READ] as? JsonPrimitive
        return if (label?.booleanOrNull == null) input else JsonObject(input - SHARES_READ)
    }
}

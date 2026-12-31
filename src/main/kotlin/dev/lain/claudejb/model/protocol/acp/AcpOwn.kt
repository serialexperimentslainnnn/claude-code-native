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

    private val BARE = Regex("mcp-([a-z]+)__(domains|tools|run)")

    private val RUN_KEYS = setOf("tool", "args")

    private val FENCED = Regex("(`{3,})\n(.*)\n\\1", RegexOption.DOT_MATCHES_ALL)

    private val TRAILING_NOTE = Regex("\\s*\\[Lumo Code note: " + Regex.escape(UNTRUSTED) + "[^\\n]*]\\s*$")

    fun map(title: String?, raw: JsonObject, servers: Set<String>): AcpTools.Mapped? {
        val input = withoutLabel(raw)
        return bare(title, servers)?.takeIf { fits(it.name, input) }?.copy(input = input)
            ?: named(title, servers)?.takeIf { it.input == input }
    }

    fun awaitsInput(title: String?, raw: JsonObject, servers: Set<String>): Boolean =
        bare(title, servers) != null && map(title, raw, servers) == null

    fun named(title: String?, servers: Set<String>): AcpTools.Mapped? {
        val (server, meta, json) = TITLE.matchEntire(title ?: return null)?.destructured ?: return null
        if (server !in servers) return null
        return mapped(server, meta, withoutLabel(arguments(json) ?: return null))
    }

    private fun bare(title: String?, servers: Set<String>): AcpTools.Mapped? {
        val (server, meta) = BARE.matchEntire(title ?: return null)?.destructured ?: return null
        return mapped(server, meta, JsonObject(emptyMap())).takeIf { server in servers }
    }

    private fun mapped(server: String, meta: String, input: JsonObject): AcpTools.Mapped =
        "mcp__${server}__$meta".let { AcpTools.Mapped(it, it, input) }

    private fun fits(name: String, input: JsonObject): Boolean = when (name.substringAfterLast("__")) {
        "run" -> (input["tool"] as? JsonPrimitive)?.isString == true && RUN_KEYS.containsAll(input.keys)
        "tools" -> input.keys == setOf("domain")
        else -> input.isEmpty()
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

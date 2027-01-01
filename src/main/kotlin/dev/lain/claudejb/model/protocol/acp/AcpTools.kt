package dev.lain.claudejb.model.protocol.acp

import dev.lain.claudejb.model.protocol.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat

object AcpTools {

    data class Mapped(val name: String, val grantName: String, val input: JsonObject)

    private enum class Shape(val tool: String, val id: String, val kind: String?) {
        BASH("Bash", "bash__run", "execute"),
        WRITE("Write", "filesystem__fs_write", null),
        EDIT("Edit", "filesystem__fs_edit", "edit"),
        READ("Read", "filesystem__fs_read", "read"),
        GREP("Grep", "filesystem__fs_search", "search"),
        FETCH("WebFetch", "web__fetch", "fetch"),
    }

    private const val FOREIGN = "lumo:"
    private const val LABEL_CHARS = 40
    private const val DIGEST_CHARS = 16
    private val UNSAFE_IN_A_GRANT = Regex("[^A-Za-z0-9_.-]+")

    fun map(call: JsonObject, cwd: String, own: Set<String> = emptySet()): Mapped {
        val raw = call["rawInput"] as? JsonObject ?: JsonObject(emptyMap())
        val name = call.str("name")
        val title = call.str("title")
        if (name == null) AcpOwn.map(title, raw, own)?.let { return it }
        val kind = call.str("kind")
        val proven = if (name != null) Shape.entries.firstOrNull { it.id == name } else provenBy(kind, title, raw)
        val grantName = proven?.tool ?: foreignGrant(name, title, raw)
        val shape = proven ?: Shape.entries.firstOrNull { name == null && it.kind != null && it.kind == kind }
            ?: return Mapped(FOREIGN + (name ?: title ?: "tool"), grantName, raw)
        return Mapped(shape.tool, grantName, JsonObject(raw + canonical(shape, call, raw, cwd)))
    }

    private fun canonical(shape: Shape, call: JsonObject, raw: JsonObject, cwd: String): Map<String, JsonPrimitive> {
        val path = (raw.str("path") ?: raw.str("file_path") ?: firstLocation(call))?.let { absolute(it, cwd) }
        val fields = when (shape) {
            Shape.BASH -> mapOf("command" to (raw.str("command") ?: raw.str("cmd") ?: call.str("title")))
            Shape.GREP -> mapOf("pattern" to (raw.str("pattern") ?: raw.str("query")), "path" to path)
            Shape.FETCH -> mapOf("url" to raw.str("url"))
            else -> mapOf("file_path" to path)
        }
        return buildMap { fields.forEach { (key, value) -> value?.let { put(key, JsonPrimitive(it)) } } }
    }

    private fun provenBy(kind: String?, title: String?, raw: JsonObject): Shape? = when (kind) {
        "execute" -> Shape.BASH.takeIf { titlesCommand(title, raw) }
        "fetch" -> Shape.FETCH.takeIf { title != null && title == raw.str("url")?.trim() }
        "edit" -> if (title != null && title == raw.str("path")) writeOrEdit(raw) else null
        else -> null
    }

    private fun titlesCommand(title: String?, raw: JsonObject): Boolean {
        val command = raw.str("command") ?: return false
        return title == command || (raw.str("cwd") != null && title == "(in ${raw.str("cwd")}) $command")
    }

    private fun writeOrEdit(raw: JsonObject): Shape? = when {
        raw.str("old_string") != null || raw["edits"] is JsonArray -> Shape.EDIT
        raw.str("content") != null -> Shape.WRITE
        else -> null
    }

    private fun foreignGrant(name: String?, title: String?, raw: JsonObject): String {
        val label = (name ?: title ?: "tool").replace(UNSAFE_IN_A_GRANT, "-").trim('-').take(LABEL_CHARS)
        val digest = MessageDigest.getInstance("SHA-256").digest("$name\n$title\n$raw".toByteArray())
        return "$FOREIGN$label#${HexFormat.of().formatHex(digest).take(DIGEST_CHARS)}"
    }

    private fun firstLocation(call: JsonObject): String? =
        ((call["locations"] as? JsonArray)?.firstOrNull() as? JsonObject)?.str("path")

    private fun absolute(path: String, cwd: String): String = Path.of(cwd).resolve(path).normalize().toString()
}

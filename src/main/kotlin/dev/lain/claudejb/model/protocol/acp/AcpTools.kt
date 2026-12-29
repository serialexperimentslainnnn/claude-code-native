package dev.lain.claudejb.model.protocol.acp

import dev.lain.claudejb.model.protocol.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.nio.file.Path

object AcpTools {

    data class Mapped(val name: String, val input: JsonObject)

    private enum class Shape(val tool: String, val suffixes: List<String>, val kind: String?) {
        BASH("Bash", listOf("bash__run"), "execute"),
        WRITE("Write", listOf("fs_write"), null),
        EDIT("Edit", listOf("fs_edit"), "edit"),
        READ("Read", listOf("fs_read"), "read"),
        GREP("Grep", listOf("fs_search"), "search"),
        FETCH("WebFetch", listOf("web__fetch"), "fetch"),
    }

    fun map(call: JsonObject, cwd: String): Mapped {
        val raw = call["rawInput"] as? JsonObject ?: JsonObject(emptyMap())
        val name = call.str("name")
        val shape = shapeOf(name, call.str("kind"))
            ?: return Mapped(name ?: call.str("title") ?: "Lumo", raw)
        val path = (raw.str("path") ?: raw.str("file_path") ?: firstLocation(call))?.let { absolute(it, cwd) }
        val extra = buildMap<String, String> {
            when (shape) {
                Shape.BASH -> (raw.str("command") ?: raw.str("cmd") ?: call.str("title"))?.let { put("command", it) }

                Shape.GREP -> {
                    (raw.str("pattern") ?: raw.str("query"))?.let { put("pattern", it) }
                    path?.let { put("path", it) }
                }

                Shape.FETCH -> raw.str("url")?.let { put("url", it) }

                else -> path?.let { put("file_path", it) }
            }
        }
        return Mapped(shape.tool, JsonObject(raw + extra.mapValues { JsonPrimitive(it.value) }))
    }

    private fun shapeOf(name: String?, kind: String?): Shape? {
        if (name != null) return Shape.entries.firstOrNull { s -> s.suffixes.any { name.endsWith(it) } }
        return Shape.entries.firstOrNull { it.kind != null && it.kind == kind }
    }

    private fun firstLocation(call: JsonObject): String? =
        ((call["locations"] as? JsonArray)?.firstOrNull() as? JsonObject)?.str("path")

    private fun absolute(path: String, cwd: String): String = Path.of(cwd).resolve(path).normalize().toString()
}

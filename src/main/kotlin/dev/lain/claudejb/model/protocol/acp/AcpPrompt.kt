package dev.lain.claudejb.model.protocol.acp

import dev.lain.claudejb.model.protocol.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonArrayBuilder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

object AcpPrompt {

    private const val OPEN = "\n\n<plugin-context>\n"

    private const val CLOSE = "\n</plugin-context>"

    private val COMMAND = Regex("/[A-Za-z][\\w:.-]*(\\s.*)?", RegexOption.DOT_MATCHES_ALL)

    fun isCommand(userLine: JsonObject): Boolean = COMMAND.matches(firstText(content(userLine)).trim())

    fun rename(title: String): JsonArray = buildJsonArray { text("/rename " + title.replace('\n', ' ')) }

    fun withoutContext(text: String): String =
        if (text.trimEnd().endsWith(CLOSE.trim())) text.substringBeforeLast(OPEN) else text

    private fun content(userLine: JsonObject): JsonElement? = (userLine["message"] as? JsonObject)?.get("content")

    private fun firstText(content: JsonElement?): String = when (content) {
        is JsonPrimitive -> content.contentOrNull.orEmpty()
        is JsonArray -> content.firstNotNullOfOrNull { (it as? JsonObject)?.str("text") }.orEmpty()
        else -> ""
    }

    fun blocks(userLine: JsonObject, context: String): JsonArray = buildJsonArray {
        when (val content = content(userLine)) {
            is JsonPrimitive -> content.contentOrNull?.let { text(it) }

            is JsonArray -> content.filterIsInstance<JsonObject>().forEach { block ->
                when (block.str("type")) {
                    "text" -> block.str("text")?.let { text(it) }

                    "image" -> (block["source"] as? JsonObject)?.let { source ->
                        addJsonObject {
                            put("type", "image")
                            put("mimeType", source.str("media_type").orEmpty())
                            put("data", source.str("data").orEmpty())
                        }
                    }
                }
            }

            else -> Unit
        }
        if (context.isNotBlank()) text(OPEN + context + CLOSE)
    }

    private fun JsonArrayBuilder.text(value: String) {
        addJsonObject {
            put("type", "text")
            put("text", value)
        }
    }
}

package dev.lain.claudejb.model.protocol.acp

import dev.lain.claudejb.model.protocol.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonArrayBuilder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

object AcpPrompt {

    fun blocks(userLine: JsonObject, prelude: String?): JsonArray = buildJsonArray {
        prelude?.takeIf { it.isNotBlank() }?.let { text(it) }
        when (val content = (userLine["message"] as? JsonObject)?.get("content")) {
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
    }

    private fun JsonArrayBuilder.text(value: String) {
        addJsonObject {
            put("type", "text")
            put("text", value)
        }
    }
}

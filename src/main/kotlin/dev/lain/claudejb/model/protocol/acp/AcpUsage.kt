package dev.lain.claudejb.model.protocol.acp

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

class AcpUsage {

    private var used = 0
    private var size = 0

    fun adopt(update: JsonObject) {
        used = update.count("used") ?: return
        size = update.count("size") ?: size
    }

    fun context(): JsonObject? {
        if (size == 0) return null
        return buildJsonObject {
            put("totalTokens", used)
            put("maxTokens", size)
            put("percentage", used * PERCENT / size)
        }
    }

    private fun JsonObject.count(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull?.takeIf { it >= 0 }

    private companion object {
        const val PERCENT = 100.0
    }
}

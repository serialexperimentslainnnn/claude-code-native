package dev.lain.claudejb.model.protocol.acp

import dev.lain.claudejb.model.protocol.intField
import dev.lain.claudejb.model.protocol.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

object AcpAnswers {

    const val NO_USAGE = "Lumo Code has not reported its context yet"

    const val LOST = "That Lumo conversation is no longer available — started a new one."

    private const val NOT_SIGNED_IN = "Not logged in to Lumo Code. Sign in with Proton to continue."

    private val AUTH_HINTS =
        listOf("http 401", "unauthorized", "invalid or expired api key", "invalid api key", "not logged in")

    private val STOPS = mapOf(
        "refusal" to "Lumo declined to continue this turn.",
        "max_tokens" to "Lumo stopped: the reply reached its token limit.",
        "max_turn_requests" to "Lumo stopped: the turn reached its request limit.",
    )

    fun failure(error: JsonObject): String {
        val text = error.str("message").orEmpty()
        val lower = text.lowercase()
        if (error.intField("code") == AcpWire.AUTH_REQUIRED || AUTH_HINTS.any { it in lower }) return NOT_SIGNED_IN
        return text.ifEmpty { "Lumo Code failed" }
    }

    fun stopped(result: JsonObject): String? = STOPS[result.str("stopReason")]

    fun unsent(count: Int): String =
        if (count == 1) "Stopped. One queued message was not sent." else "Stopped. $count queued messages were not sent."

    fun servers(offered: JsonArray): JsonObject = buildJsonObject {
        putJsonArray("mcpServers") {
            offered.filterIsInstance<JsonObject>().forEach { server ->
                addJsonObject {
                    put("name", server.str("name"))
                    put("status", "offered")
                }
            }
        }
    }

    fun version(agentVersion: String): JsonObject = buildJsonObject { put("version", agentVersion) }
}

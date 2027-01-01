package dev.lain.claudejb.controller.session.control

import dev.lain.claudejb.model.protocol.str
import dev.lain.claudejb.model.session.transcript.SessionRef
import dev.lain.claudejb.model.settings.Provider
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.time.Instant

internal object LumoSessions {

    val ASK = Ask("list_sessions") { payload ->
        (payload?.get("sessions") as? JsonArray)?.filterIsInstance<JsonObject>()?.mapNotNull(::ref)
    }

    private fun ref(session: JsonObject): SessionRef? {
        val id = session.str("sessionId")?.takeIf { it.isNotBlank() } ?: return null
        return SessionRef(
            sessionId = id,
            title = session.str("title")?.takeIf { it.isNotBlank() } ?: id,
            lastModified = session.str("updatedAt")?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0L,
            provider = Provider.LUMO,
        )
    }
}

package dev.lain.claudejb.controller.session.control

import dev.lain.claudejb.model.protocol.ClaudeJson
import dev.lain.claudejb.model.settings.Provider
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.Instant

class LumoSessionsTest {

    private fun decode(json: String) = LumoSessions.ASK.decode(ClaudeJson.parseToJsonElement(json).jsonObject)

    @Test
    fun `lumo's sessions become references that reopen on Lumo`() {
        val refs = checkNotNull(
            decode(
                """{"sessions":[{"sessionId":"s0","title":"Old","updatedAt":"2026-12-30T10:00:00Z"},{"sessionId":"s1"},{"title":"no id"}]}""",
            ),
        )
        assertEquals(listOf("s0", "s1"), refs.map { it.sessionId })
        assertEquals(listOf("Old", "s1"), refs.map { it.title })
        assertEquals(Instant.parse("2026-12-30T10:00:00Z").toEpochMilli(), refs.first().lastModified)
        assertEquals(0L, refs.last().lastModified)
        assertEquals(setOf(Provider.LUMO), refs.mapTo(HashSet()) { it.provider })
    }

    @Test
    fun `an answer without a list is no answer`() {
        assertNull(decode("{}"))
        assertNull(LumoSessions.ASK.decode(null))
    }
}

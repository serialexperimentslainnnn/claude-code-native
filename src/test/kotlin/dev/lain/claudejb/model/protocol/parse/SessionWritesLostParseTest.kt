package dev.lain.claudejb.model.protocol.parse

import dev.lain.claudejb.model.protocol.ClaudeEvent
import dev.lain.claudejb.model.protocol.models.SessionWritesLostInfo
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SessionWritesLostParseTest {

    @Test
    fun `session_writes_lost decodes the cause and what was lost`() {
        val line = """{"type":"system","subtype":"session_writes_lost","error_code":"ENOSPC",
            "lost":["transcript","global_config"],"transcript_session_ids":["s1"],"uuid":"u","session_id":"s1"}
        """.trimIndent()
        val expected = ClaudeEvent.SessionWritesLost(SessionWritesLostInfo("ENOSPC", listOf("transcript", "global_config")))
        assertEquals(listOf(expected), ProtocolParser.parse(line))
    }
}

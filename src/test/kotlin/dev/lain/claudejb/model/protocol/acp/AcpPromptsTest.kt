package dev.lain.claudejb.model.protocol.acp

import dev.lain.claudejb.model.protocol.ClaudeJson
import dev.lain.claudejb.model.protocol.control.ControlProtocol
import dev.lain.claudejb.model.protocol.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AcpPromptsTest {

    private val prompts = AcpPrompts(
        AcpLaunch(
            cwd = "/work",
            mcpServers = JsonArray(emptyList()),
            resumeId = null,
            mode = "ask",
            model = null,
            prelude = "",
            account = "",
            clientVersion = "6.5.0",
        ),
    )

    private fun sent(text: String): String {
        prompts.message(ClaudeJson.parseToJsonElement(ControlProtocol.userMessage(text)).jsonObject)
        val blocks = checkNotNull(prompts.next())
        prompts.settle()
        return blocks.joinToString("") { (it as JsonObject).str("text").orEmpty() }
    }

    @Test
    fun `what was denied goes with the next message and with no other`() {
        prompts.denied("Bash: the guard refused it")
        val next = sent("why")
        assertTrue(next.startsWith("why"), next)
        assertTrue(next.contains("- Bash: the guard refused it"), next)
        assertEquals("again", sent("again"))
    }

    @Test
    fun `a command carries no denial and leaves it for the message after`() {
        prompts.denied("Bash: the guard refused it")
        assertEquals("/compact", sent("/compact"))
        assertTrue(sent("why").contains("- Bash: the guard refused it"))
    }

    @Test
    fun `only the latest denials are kept`() {
        (1..9).forEach { prompts.denied("call $it: refused") }
        val next = sent("why")
        assertFalse(next.contains("call 1:"), next)
        assertTrue(next.contains("call 2:") && next.contains("call 9:"), next)
    }
}

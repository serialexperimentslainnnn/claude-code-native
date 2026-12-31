package dev.lain.claudejb.model.session.launch

import dev.lain.claudejb.model.session.transcript.EntryDTO
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CarriedConversationTest {

    @Test
    fun `a fork carries what the user and the agent said, and nothing else`() {
        val digest = CarriedConversation.digest(
            listOf(
                EntryDTO("USER", "fix the test"),
                EntryDTO("TOOL", "code ▸ read_file"),
                EntryDTO("TOOL_OUTPUT", "file body"),
                EntryDTO("ASSISTANT", "done"),
            ),
        )
        assertTrue(digest.endsWith("User: fix the test\n\nAssistant: done"))
        assertFalse("file body" in digest)
    }

    @Test
    fun `a chat with nothing said carries nothing`() {
        assertEquals("", CarriedConversation.digest(listOf(EntryDTO("SYSTEM", "Lumo Code ready."))))
    }

    @Test
    fun `a long conversation carries its end`() {
        val digest = CarriedConversation.digest(listOf(EntryDTO("USER", "a".repeat(50_000) + "END")))
        assertTrue(digest.endsWith("END"))
        assertTrue(digest.length < 41_000)
    }
}

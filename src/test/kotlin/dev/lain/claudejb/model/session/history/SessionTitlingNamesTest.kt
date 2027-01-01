package dev.lain.claudejb.model.session.history

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SessionTitlingNamesTest {

    private var title = "Chat 1"

    private var changes = 0

    private val titling = SessionTitling({ title }, { title = it }, { changes++ }) { _, _ -> }

    @Test
    fun `a chat without a name takes its title from the first prompt`() {
        titling.fromPrompt("\nFix the flaky test\nand the docs")
        assertEquals("Fix the flaky test", title)
        titling.fromPrompt("Fix the flaky test")
        assertEquals(1, changes)
    }

    @Test
    fun `a name the session was given outranks the prompt from then on`() {
        titling.named("Release notes")
        titling.fromPrompt("Fix the flaky test")
        assertEquals("Release notes", title)
    }

    @Test
    fun `a rename by the user is not replaced by the prompt either`() {
        titling.markRenamed()
        titling.fromPrompt("Fix the flaky test")
        assertEquals("Chat 1", title)
    }
}

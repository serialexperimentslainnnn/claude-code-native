package dev.lain.claudejb.controller.session.history

import dev.lain.claudejb.model.settings.Provider
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class OpenChatTest {

    @Test
    fun `an open chat is stored with the provider of its tab and read back the same`() {
        Provider.entries.forEach { provider ->
            val chat = OpenChat("0f1f1931-cf99", provider)
            assertEquals(chat, OpenChat.parse(chat.encoded))
        }
        assertEquals("s1@lumo", OpenChat("s1", Provider.LUMO).encoded)
    }

    @Test
    fun `an id stored before tabs had a provider is read without one`() {
        assertEquals(OpenChat("0f1f1931-cf99", null), OpenChat.parse("0f1f1931-cf99"))
        assertEquals("0f1f1931-cf99", OpenChat("0f1f1931-cf99", null).encoded)
    }
}

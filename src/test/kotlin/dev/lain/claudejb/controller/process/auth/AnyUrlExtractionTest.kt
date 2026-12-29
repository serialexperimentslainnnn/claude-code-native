package dev.lain.claudejb.controller.process.auth

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class AnyUrlExtractionTest {

    private val esc = "\u001B"

    @Test
    fun `the first link in the output is taken whatever its path, without the ANSI or trailing punctuation`() {
        val out = "$esc[36mOpen this link to sign in:$esc[0m https://account.proton.me/lumo/auth?state=a1&code=x.\r\n"
        assertEquals("https://account.proton.me/lumo/auth?state=a1&code=x", LoginOutputParser.extractAnyUrl(out))
    }

    @Test
    fun `no link yet returns null`() {
        assertNull(LoginOutputParser.extractAnyUrl("Waiting for the browser…"))
    }
}

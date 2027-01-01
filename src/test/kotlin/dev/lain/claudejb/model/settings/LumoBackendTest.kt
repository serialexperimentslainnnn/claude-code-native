package dev.lain.claudejb.model.settings

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LumoBackendTest {

    @Test
    fun `the Lumo backend adds nothing, the Proton session or LUMO_API_KEY carry it`() {
        assertTrue(LumoBackend.LUMO.launchEnv("ignored").isEmpty())
        assertFalse(LumoBackend.LUMO.needsKey)
    }

    @Test
    fun `a keyed backend names itself and hands its key under the variable lumo reads`() {
        assertEquals(
            mapOf("LUMO_PROVIDER" to "openai", "OPENAI_API_KEY" to "sk-o"),
            LumoBackend.OPENAI.launchEnv(" sk-o "),
        )
        assertEquals(
            mapOf("LUMO_PROVIDER" to "anthropic", "ANTHROPIC_API_KEY" to "sk-ant-1"),
            LumoBackend.ANTHROPIC.launchEnv("sk-ant-1"),
        )
        assertEquals("OPENROUTER_API_KEY", LumoBackend.OPENROUTER.keyEnv)
        assertTrue(LumoBackend.ANTHROPIC.expectsAnthropicKey)
        assertFalse(LumoBackend.OPENAI.expectsAnthropicKey)
    }

    @Test
    fun `a keyed backend without a key still names itself but sends no empty variable`() {
        assertEquals(mapOf("LUMO_PROVIDER" to "openai"), LumoBackend.OPENAI.launchEnv(""))
        assertEquals(mapOf("LUMO_PROVIDER" to "openrouter"), LumoBackend.OPENROUTER.launchEnv(null))
    }

    @Test
    fun `local backends need no key`() {
        listOf(LumoBackend.OLLAMA, LumoBackend.LMSTUDIO).forEach {
            assertFalse(it.needsKey)
            assertEquals(mapOf("LUMO_PROVIDER" to it.id), it.launchEnv(null))
        }
    }

    @Test
    fun `fromId resolves known ids and falls back to Lumo`() {
        assertEquals(LumoBackend.OLLAMA, LumoBackend.fromId("ollama"))
        assertEquals(LumoBackend.LUMO, LumoBackend.fromId(null))
        assertEquals(LumoBackend.LUMO, LumoBackend.fromId("nope"))
    }
}

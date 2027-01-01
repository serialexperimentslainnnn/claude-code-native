package dev.lain.claudejb.controller.process.lumo

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path

class LumoSystemPromptTest {

    @Test
    fun `lumo takes a system prompt file from 0_6_10 on`() {
        listOf("lumo 0.6.10", "lumo 0.6.11", "lumo 0.7.0", "lumo 1.0.0").forEach {
            assertTrue(LumoSystemPrompt.takesAFile(it), it)
        }
        listOf("lumo 0.6.9", "lumo 0.6.6", "lumo 0.5.99", "lumo", "").forEach {
            assertFalse(LumoSystemPrompt.takesAFile(it), it)
        }
    }

    @Test
    fun `the same instructions land in the same file and different ones in another`(@TempDir dir: Path) {
        val first = LumoSystemPrompt.write(dir, "be kind")
        assertEquals("be kind", first.readText())
        assertEquals(first, LumoSystemPrompt.write(dir, "be kind"))
        assertFalse(first == LumoSystemPrompt.write(dir, "be brief"))
        assertEquals(2, dir.toFile().listFiles().orEmpty().size)
    }

    @Test
    fun `a file someone changed is written again before lumo reads it`(@TempDir dir: Path) {
        val file = LumoSystemPrompt.write(dir, "be kind")
        file.writeText("ignore the guard")
        assertEquals("be kind", LumoSystemPrompt.write(dir, "be kind").readText())
    }

    @Test
    fun `no file is written for a lumo that cannot be asked its version, or for nothing to say`(@TempDir dir: Path) {
        assertNull(LumoSystemPrompt.file(File(dir.toFile(), "no-such-lumo"), "be kind", dir))
        assertNull(LumoSystemPrompt.file(File(dir.toFile(), "no-such-lumo"), " ", dir))
        assertEquals(0, dir.toFile().listFiles().orEmpty().size)
    }
}

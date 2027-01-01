package dev.lain.claudejb.model.session.history

import dev.lain.claudejb.model.protocol.ClaudeJson
import dev.lain.claudejb.model.protocol.models.RecalledLine
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RecalledRowsTest {

    private val ownRead = RecalledLine(
        role = RecalledLine.TOOL,
        text = "code: run …",
        name = "mcp__code__run",
        input = ClaudeJson.parseToJsonElement("""{"tool":"read_file","args":{"path":"a.kt"}}""").jsonObject,
        output = "ok",
    )

    @Test
    fun `what was said comes back as the rows the chat already draws`() {
        val rows = RecalledRows.of(listOf(RecalledLine(RecalledLine.USER, "hi"), RecalledLine(RecalledLine.ASSISTANT, "hello")), 10)
        assertEquals(listOf("USER" to "hi", "ASSISTANT" to "hello"), rows.map { it.speaker to it.text })
    }

    @Test
    fun `an own call is labelled like a live one and its output hangs from it`() {
        val (call, output) = RecalledRows.of(listOf(ownRead), 10)
        assertEquals("code ▸ read_file ▸ a.kt", call.text)
        assertEquals("mcp__code__run", call.meta)
        assertEquals("a.kt", call.filePath)
        assertEquals(call.toolUseId, output.toolUseId)
        assertEquals("TOOL_OUTPUT" to "ok", output.speaker to output.text)
    }

    @Test
    fun `a failed foreign call keeps lumo's title and is marked failed`() {
        val failed = RecalledLine(RecalledLine.TOOL, "make test", output = "exit 2", failed = true)
        val (call, output) = RecalledRows.of(listOf(failed), 10)
        assertEquals("make test", call.text)
        assertTrue(call.failed)
        assertEquals("error", output.meta)
    }

    @Test
    fun `only the last lines are kept`() {
        val lines = (1..5).map { RecalledLine(RecalledLine.USER, "m$it") }
        assertEquals(listOf("m4", "m5"), RecalledRows.of(lines, 2).map { it.text })
    }
}

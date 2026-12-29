package dev.lain.claudejb.model.protocol.acp

import dev.lain.claudejb.model.protocol.ClaudeJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AcpToolsTest {

    private fun map(call: String) = AcpTools.map(ClaudeJson.parseToJsonElement(call).jsonObject, "/work")

    @Test
    fun `a lumo shell call becomes Bash with its command`() {
        val mapped = map("""{"name":"bash__run","rawInput":{"command":"ls -la"}}""")
        assertEquals("Bash", mapped.name)
        assertEquals("ls -la", mapped.input.str("command"))
    }

    @Test
    fun `file tools carry an absolute file_path resolved against the cwd`() {
        val write = map("""{"name":"filesystem__fs_write","rawInput":{"path":"src/a.kt","content":"x"}}""")
        assertEquals("Write", write.name)
        assertEquals("/work/src/a.kt", write.input.str("file_path"))
        assertEquals("x", write.input.str("content"))
        assertEquals("Edit", map("""{"name":"filesystem__fs_edit","rawInput":{"path":"/etc/hosts"}}""").name)
        assertEquals(
            "/etc/hosts",
            map("""{"name":"filesystem__fs_read","rawInput":{"path":"/etc/hosts"}}""").input.str("file_path"),
        )
    }

    @Test
    fun `the path climbs out of the cwd as written, so the guard sees where it really goes`() {
        val mapped = map("""{"name":"filesystem__fs_read","rawInput":{"path":"../../etc/passwd"}}""")
        assertEquals("/etc/passwd", mapped.input.str("file_path"))
    }

    @Test
    fun `without a name the ACP kind decides`() {
        assertEquals("Bash", map("""{"kind":"execute","title":"make","rawInput":{}}""").name)
        assertEquals("make", map("""{"kind":"execute","title":"make","rawInput":{}}""").input.str("command"))
        assertEquals("Read", map("""{"kind":"read","locations":[{"path":"/a"}]}""").name)
    }

    @Test
    fun `an unknown tool keeps its own name and input`() {
        val mapped = map("""{"name":"code__run","rawInput":{"tool":"read_file"}}""")
        assertEquals("code__run", mapped.name)
        assertEquals("read_file", mapped.input.str("tool"))
    }
}

private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

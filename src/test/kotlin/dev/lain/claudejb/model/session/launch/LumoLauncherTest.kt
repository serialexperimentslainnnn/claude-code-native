package dev.lain.claudejb.model.session.launch

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.io.File

class LumoLauncherTest {

    @Test
    fun `lumo always starts in ask, or plan, so every tool reaches the guard`() {
        for (mode in listOf("default", "acceptEdits", "bypassPermissions")) {
            assertEquals(
                listOf("--mode", "ask", "acp", "-C", "/w"),
                LumoLauncher.args(LaunchOptions(permissionMode = mode), "/w"),
            )
        }
        assertEquals("plan", LumoLauncher.args(LaunchOptions(permissionMode = "plan"), "/w")[1])
    }

    @Test
    fun `the IDE servers are offered as stdio entries through the helper`() {
        val opts = LaunchOptions(ideIntegration = true, ideSockets = mapOf(IdeServer.entries.first() to "/s.sock"))
        val helper = McpConfigBuilder.HelperParams(File("/jdk/bin/java"), File("/lib/helper.jar"))
        val entry = LumoLauncher.mcpServers(opts, helper).single() as JsonObject
        assertEquals(IdeServer.entries.first().mcpName, entry.str("name"))
        assertEquals("/jdk/bin/java", entry.str("command"))
        assertEquals("\"/s.sock\"", (entry["args"] as JsonArray).last().toString())
        assertEquals(0, (entry["env"] as JsonArray).size)
        assertNull(entry["type"])
    }

    @Test
    fun `custom servers convert their env map to name value pairs`() {
        val opts =
            LaunchOptions(customMcpServers = """{"x":{"command":"/bin/x","env":{"K":"V"}},"h":{"url":"https://h"}}""")
        val servers = LumoLauncher.mcpServers(opts, null).map { it as JsonObject }
        val env = (servers.first { it.str("name") == "x" }["env"] as JsonArray).single() as JsonObject
        assertEquals("K", env.str("name"))
        assertEquals("V", env.str("value"))
        assertEquals("http", servers.first { it.str("name") == "h" }.str("type"))
    }
}

private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

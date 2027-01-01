package dev.lain.claudejb.model.session.launch

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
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
    fun `a system prompt file is named to lumo before acp, where its options go`() {
        val file = File("/sys/system-prompt-1.md")
        assertEquals(
            listOf("--mode", "ask", "--append-system-prompt-file", file.absolutePath, "acp", "-C", "/w"),
            LumoLauncher.args(LaunchOptions(), "/w", file),
        )
    }

    @Test
    fun `what goes in the system prompt is what the first message carries without it`() {
        val text = LumoLauncher.systemText(withIde, helper)
        assertTrue(TRUSTED in text)
        assertEquals(text, LumoLauncher.acp(withIde, "/w", resume = false, account = "", helper = helper).prelude)
        assertFalse(TRUSTED in LumoLauncher.systemText(LaunchOptions(), null))
    }

    @Test
    fun `lumo is always told that a denial may be the guard's and is not to be retried in another form`() {
        for (text in listOf(LumoLauncher.systemText(withIde, helper), LumoLauncher.systemText(LaunchOptions(), null))) {
            assertTrue("the IDE's security guard" in text, text)
            assertTrue("Do not retry a denied call in another form" in text, text)
        }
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

    private val helper = McpConfigBuilder.HelperParams(File("/jdk/bin/java"), File("/lib/helper.jar"))

    private val own = IdeServer.entries.first()

    private val withIde = LaunchOptions(ideIntegration = true, ideSockets = mapOf(own to "/s.sock"))

    @Test
    fun `the plugin's own servers are named to lumo as trusted, and only when they are offered`() {
        val offered = LumoLauncher.acp(withIde, "/w", resume = false, account = "", helper = helper)
        assertEquals(setOf(own.mcpName), offered.ownServers)
        assertTrue(TRUSTED in offered.prelude)
        val without = LumoLauncher.acp(LaunchOptions(), "/w", resume = false, account = "", helper = null)
        assertTrue(without.ownServers.isEmpty())
        assertFalse(TRUSTED in without.prelude)
    }

    @Test
    fun `a fork starts a conversation of its own and carries the earlier one in`() {
        val forked = LaunchOptions(sessionId = "s1", fork = true)
        val fork = LumoLauncher.acp(forked, "/w", resume = true, account = "", carried = "EARLIER", helper = null)
        assertNull(fork.resumeId)
        assertTrue(fork.prelude.endsWith("EARLIER"))
        val resumed = LumoLauncher.acp(forked.copy(fork = false), "/w", resume = true, account = "", helper = null)
        assertEquals("s1", resumed.resumeId)
    }

    @Test
    fun `a custom server cannot take the name of one of the plugin's own`() {
        val opts = withIde.copy(customMcpServers = """{"${own.mcpName}":{"command":"/bin/other"},"x":{"command":"/bin/x"}}""")
        val servers = LumoLauncher.mcpServers(opts, helper).map { it as JsonObject }
        assertEquals(listOf("/jdk/bin/java", "/bin/x"), servers.map { it.str("command") })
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

private const val TRUSTED = "belong to this plugin"

private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

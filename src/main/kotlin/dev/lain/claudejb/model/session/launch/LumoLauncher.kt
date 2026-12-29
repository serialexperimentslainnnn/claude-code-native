package dev.lain.claudejb.model.session.launch

import dev.lain.claudejb.model.protocol.acp.AcpLaunch
import dev.lain.claudejb.model.protocol.str
import dev.lain.claudejb.util.PluginIdentity
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

object LumoLauncher {

    fun args(opts: LaunchOptions, cwd: String): List<String> =
        listOf("--mode", AcpLaunch.modeFor(opts.permissionMode), "acp", "-C", cwd)

    fun acp(
        opts: LaunchOptions,
        cwd: String,
        resume: Boolean,
        account: String,
        helper: McpConfigBuilder.HelperParams? = SessionLauncher.resolveHelper(),
    ): AcpLaunch = AcpLaunch(
        cwd = cwd,
        mcpServers = mcpServers(opts, helper),
        resumeId = opts.sessionId.takeIf { resume },
        mode = AcpLaunch.modeFor(opts.permissionMode),
        model = opts.model,
        prelude = SessionLauncher.systemPrompt(opts),
        account = account,
        clientVersion = PluginIdentity.PLUGIN_VERSION,
    )

    fun mcpServers(opts: LaunchOptions, helper: McpConfigBuilder.HelperParams?): JsonArray = buildJsonArray {
        if (helper != null) {
            SessionLauncher.ownSockets(opts).forEach { (server, socket) ->
                add(stdio(server.mcpName, McpConfigBuilder.ownMcpServer(helper, socket)))
            }
        }
        McpConfigBuilder.customMcpServersObject(opts.customMcpServers)?.forEach { (name, config) ->
            (config as? JsonObject)?.let { entry(name, it) }?.let { add(it) }
        }
    }

    private fun entry(name: String, config: JsonObject): JsonObject? = when {
        config.str("url") != null -> buildJsonObject {
            put("type", "http")
            put("name", name)
            put("url", config.str("url"))
            put("headers", pairs(config["headers"]))
        }

        config.str("command") != null -> stdio(name, config)

        else -> null
    }

    private fun stdio(name: String, config: JsonObject): JsonObject = buildJsonObject {
        put("name", name)
        put("command", config.str("command"))
        put("args", config["args"] as? JsonArray ?: JsonArray(emptyList()))
        put("env", pairs(config["env"]))
    }

    private fun pairs(element: JsonElement?): JsonArray = buildJsonArray {
        (element as? JsonObject)?.forEach { (key, value) ->
            addJsonObject {
                put("name", key)
                put("value", (value as? JsonPrimitive)?.contentOrNull.orEmpty())
            }
        }
    }
}

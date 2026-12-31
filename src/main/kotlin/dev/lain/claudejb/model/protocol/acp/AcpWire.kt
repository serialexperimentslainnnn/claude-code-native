package dev.lain.claudejb.model.protocol.acp

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

object AcpWire {

    const val PROTOCOL_VERSION = 1

    const val AUTH_REQUIRED = -32000

    const val METHOD_NOT_FOUND = -32601

    fun request(id: Long, method: String, params: JsonObject): String = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        put("method", method)
        put("params", params)
    }.toString()

    fun notification(method: String, params: JsonObject): String = buildJsonObject {
        put("jsonrpc", "2.0")
        put("method", method)
        put("params", params)
    }.toString()

    fun result(id: JsonElement, result: JsonObject): String = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        put("result", result)
    }.toString()

    fun error(id: JsonElement, code: Int, message: String): String = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        putJsonObject("error") {
            put("code", code)
            put("message", message)
        }
    }.toString()

    fun initialize(clientVersion: String): JsonObject = buildJsonObject {
        put("protocolVersion", PROTOCOL_VERSION)
        putJsonObject("clientCapabilities") {
            putJsonObject("fs") {
                put("readTextFile", false)
                put("writeTextFile", false)
            }
            put("terminal", false)
        }
        putJsonObject("clientInfo") {
            put("name", "claude-code-native")
            put("title", "Claude Code Native")
            put("version", clientVersion)
        }
    }

    fun newSession(cwd: String, mcpServers: JsonArray): JsonObject = buildJsonObject {
        put("cwd", cwd)
        put("mcpServers", mcpServers)
    }

    fun loadSession(sessionId: String, cwd: String, mcpServers: JsonArray): JsonObject = buildJsonObject {
        put("sessionId", sessionId)
        put("cwd", cwd)
        put("mcpServers", mcpServers)
    }

    fun prompt(sessionId: String, blocks: JsonArray): JsonObject = buildJsonObject {
        put("sessionId", sessionId)
        put("prompt", blocks)
    }

    fun listSessions(cwd: String): JsonObject = buildJsonObject { put("cwd", cwd) }

    fun session(sessionId: String): JsonObject = buildJsonObject { put("sessionId", sessionId) }

    fun setConfig(sessionId: String, configId: String, value: String): JsonObject = buildJsonObject {
        put("sessionId", sessionId)
        put("configId", configId)
        put("value", value)
    }

    fun selected(optionId: String): JsonObject = buildJsonObject {
        putJsonObject("outcome") {
            put("outcome", "selected")
            put("optionId", optionId)
        }
    }

    fun cancelled(): JsonObject = buildJsonObject {
        putJsonObject("outcome") { put("outcome", "cancelled") }
    }
}

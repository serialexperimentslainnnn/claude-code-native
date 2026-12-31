package dev.lain.claudejb.model.protocol.acp

import dev.lain.claudejb.model.protocol.ClaudeJson
import dev.lain.claudejb.model.protocol.models.RecalledLine
import dev.lain.claudejb.model.protocol.models.SessionRecalledInfo
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

object HostLines {

    fun init(sessionId: String, model: String, cwd: String, permissionMode: String, version: String): String =
        buildJsonObject {
            put("type", "system")
            put("subtype", "init")
            put("session_id", sessionId)
            put("model", model)
            put("cwd", cwd)
            put("permissionMode", permissionMode)
            put("claude_code_version", version)
        }.toString()

    fun notice(text: String): String = buildJsonObject {
        put("type", "system")
        put("subtype", "local_command_output")
        put("content", text)
    }.toString()

    fun recalled(title: String, lines: List<RecalledLine>): String {
        val info = ClaudeJson.encodeToJsonElement(SessionRecalledInfo.serializer(), SessionRecalledInfo(title, lines))
        val head = buildJsonObject {
            put("type", "system")
            put("subtype", "session_recalled")
        }
        return JsonObject(info.jsonObject + head).toString()
    }

    fun commands(commands: JsonArray): String = buildJsonObject {
        put("type", "system")
        put("subtype", "commands_changed")
        put("commands", commands)
    }.toString()

    fun messageStart(): String = stream(buildJsonObject { put("type", "message_start") })

    fun blockStop(): String = stream(buildJsonObject { put("type", "content_block_stop") })

    fun outputUsage(tokens: Int): String = stream(
        buildJsonObject {
            put("type", "message_delta")
            putJsonObject("usage") { put("output_tokens", tokens) }
        },
    )

    fun thinkingTokens(tokens: Int): String = buildJsonObject {
        put("type", "system")
        put("subtype", "thinking_tokens")
        put("estimated_tokens", tokens)
    }.toString()

    fun textDelta(text: String): String = delta("text_delta", "text", text)

    fun thinkingDelta(text: String): String = delta("thinking_delta", "thinking", text)

    private fun delta(type: String, field: String, text: String): String = stream(
        buildJsonObject {
            put("type", "content_block_delta")
            putJsonObject("delta") {
                put("type", type)
                put(field, text)
            }
        },
    )

    private fun stream(event: JsonObject): String = buildJsonObject {
        put("type", "stream_event")
        put("event", event)
        put("parent_tool_use_id", JsonNull)
    }.toString()

    fun assistantText(text: String): String = assistant(
        buildJsonObject {
            put("type", "text")
            put("text", text)
        },
    )

    fun assistantThinking(text: String): String = assistant(
        buildJsonObject {
            put("type", "thinking")
            put("thinking", text)
        },
    )

    fun toolUse(id: String, name: String, input: JsonObject): String = assistant(
        buildJsonObject {
            put("type", "tool_use")
            put("id", id)
            put("name", name)
            put("input", input)
        },
    )

    private fun assistant(block: JsonObject): String = buildJsonObject {
        put("type", "assistant")
        putJsonObject("message") {
            put("role", "assistant")
            putJsonArray("content") { add(block) }
        }
        put("parent_tool_use_id", JsonNull)
    }.toString()

    fun toolResult(id: String, text: String, isError: Boolean): String = buildJsonObject {
        put("type", "user")
        putJsonObject("message") {
            put("role", "user")
            putJsonArray("content") {
                addJsonObject {
                    put("type", "tool_result")
                    put("tool_use_id", id)
                    put("content", text)
                    put("is_error", isError)
                }
            }
        }
        put("parent_tool_use_id", JsonNull)
    }.toString()

    fun result(sessionId: String, isError: Boolean, text: String): String = buildJsonObject {
        put("type", "result")
        put("subtype", if (isError) "error_during_execution" else "success")
        put("is_error", isError)
        put("result", text)
        put("session_id", sessionId)
        put("num_turns", 1)
    }.toString()

    fun canUseTool(requestId: String, tool: AcpTools.Mapped, title: String?, toolUseId: String): String =
        buildJsonObject {
            put("type", "control_request")
            put("request_id", requestId)
            putJsonObject("request") {
                put("subtype", "can_use_tool")
                put("tool_name", tool.grantName)
                put("input", tool.input)
                title?.let { put("title", it) }
                put("tool_use_id", toolUseId)
            }
        }.toString()

    fun cancel(requestId: String): String = buildJsonObject {
        put("type", "control_cancel_request")
        put("request_id", requestId)
    }.toString()
}

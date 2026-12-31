package dev.lain.claudejb.model.protocol.acp

import kotlinx.serialization.json.JsonArray

data class AcpLaunch(
    val cwd: String,
    val mcpServers: JsonArray,
    val resumeId: String?,
    val mode: String,
    val model: String?,
    val prelude: String,
    val account: String,
    val clientVersion: String,
    val rules: String = "",
    val ownServers: Set<String> = emptySet(),
) {
    companion object {
        fun modeFor(permissionMode: String): String = if (permissionMode == "plan") "plan" else "ask"

        fun hostModeFor(lumoMode: String): String = if (lumoMode == "plan") "plan" else "default"
    }
}

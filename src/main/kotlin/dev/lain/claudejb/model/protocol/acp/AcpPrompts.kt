package dev.lain.claudejb.model.protocol.acp

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

class AcpPrompts(private val launch: AcpLaunch) {

    private sealed interface Next {
        class Message(val line: JsonObject) : Next
        class Rename(val title: String) : Next
    }

    private val queue = ArrayDeque<Next>()
    private var current: Next? = null
    private var prelude: String? = launch.prelude.takeIf { launch.resumeId == null }

    val renaming: Boolean get() = current is Next.Rename

    val waiting: Int get() = queue.count { it is Next.Message }

    fun message(line: JsonObject) = queue.addLast(Next.Message(line))

    fun rename(title: String) {
        queue.removeAll { it is Next.Rename }
        queue.addLast(Next.Rename(title))
    }

    fun startAfresh() {
        prelude = launch.prelude
    }

    fun next(): JsonArray? {
        if (current != null) return null
        val next = queue.removeFirstOrNull() ?: return null
        current = next
        return when (next) {
            is Next.Rename -> AcpPrompt.rename(next.title)
            is Next.Message -> blocks(next.line)
        }
    }

    fun settle() {
        current = null
    }

    fun dropMessages() {
        queue.removeAll { it is Next.Message }
    }

    private fun blocks(line: JsonObject): JsonArray {
        if (AcpPrompt.isCommand(line)) return AcpPrompt.blocks(line, "")
        val context = prelude ?: launch.rules
        prelude = null
        return AcpPrompt.blocks(line, context)
    }
}

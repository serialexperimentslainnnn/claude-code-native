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
    private val denials = ArrayDeque<String>()

    val renaming: Boolean get() = current is Next.Rename

    val waiting: Int get() = queue.count { it is Next.Message }

    fun message(line: JsonObject) = queue.addLast(Next.Message(line))

    fun rename(title: String) {
        queue.removeAll { it is Next.Rename }
        queue.addLast(Next.Rename(title))
    }

    fun denied(note: String) {
        if (denials.size == MAX_DENIALS) denials.removeFirst()
        denials.addLast(note)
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
        val context = listOf(prelude ?: launch.rules, denialNote()).filter { it.isNotBlank() }.joinToString("\n\n")
        prelude = null
        return AcpPrompt.blocks(line, context)
    }

    private fun denialNote(): String {
        if (denials.isEmpty()) return ""
        return (DENIED + denials.joinToString("\n") { "- $it" }).also { denials.clear() }
    }

    private companion object {
        const val MAX_DENIALS = 8
        const val DENIED = "Tool calls denied since your last message, and what the IDE answered:\n"
    }
}

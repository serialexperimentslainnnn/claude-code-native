package dev.lain.claudejb.model.session.launch

import dev.lain.claudejb.model.session.transcript.EntryDTO

object CarriedConversation {

    private const val MAX_CHARS = 40_000

    private const val HEAD = "This chat continues an earlier conversation with the user. What was said in it, oldest first:"

    private val SAID = mapOf("USER" to "User", "ASSISTANT" to "Assistant")

    fun digest(entries: List<EntryDTO>): String {
        val said = entries.mapNotNull { entry -> SAID[entry.speaker]?.let { "$it: ${entry.text}" } }.joinToString("\n\n")
        return if (said.isBlank()) "" else HEAD + "\n\n" + said.takeLast(MAX_CHARS)
    }
}

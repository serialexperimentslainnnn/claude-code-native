package dev.lain.claudejb.model.session.history

import dev.lain.claudejb.model.mcp.OwnTools
import dev.lain.claudejb.model.protocol.models.RecalledLine
import dev.lain.claudejb.model.session.transcript.EntryDTO

object RecalledRows {

    fun of(lines: List<RecalledLine>, cap: Int): List<EntryDTO> =
        lines.takeLast(cap).flatMapIndexed { index, line ->
            when (line.role) {
                RecalledLine.USER -> listOf(EntryDTO("USER", line.text))
                RecalledLine.ASSISTANT -> listOf(EntryDTO("ASSISTANT", line.text))
                RecalledLine.TOOL -> tool(line, "recalled-$index")
                else -> emptyList()
            }
        }

    private fun tool(line: RecalledLine, id: String): List<EntryDTO> {
        val own = OwnTools.parse(line.name, line.input)
        val args = OwnTools.argsOf(line.input)
        val call = EntryDTO(
            "TOOL",
            own?.let { OwnTools.label(it, args) } ?: line.text,
            meta = line.name.ifEmpty { null },
            toolUseId = id,
            filePath = own?.let { OwnTools.path(args) },
            commandText = own?.let { OwnTools.command(it, args) },
            messageText = own?.let { OwnTools.detailsToon(it, args) },
            failed = line.failed,
        )
        if (line.output.isBlank()) return listOf(call)
        return listOf(call, EntryDTO("TOOL_OUTPUT", line.output, meta = "error".takeIf { line.failed }, toolUseId = id))
    }
}

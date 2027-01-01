package dev.lain.claudejb.controller.mcp.tools.ops

import com.intellij.openapi.util.text.StringUtil
import dev.lain.claudejb.controller.mcp.tools.code.ProblemsViewAccess
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal class TabProblems(private val group: String, private val tabNames: List<String>, private val unread: String) {

    class Report(val json: JsonObject, val tabId: String?)

    fun report(entries: List<ProblemsViewAccess.Entry>, tabs: List<ProblemsViewAccess.Tab>, max: Int): Report {
        val rows = entries.filter { it.group?.contains(group, ignoreCase = true) == true }
        val tab = tabs.firstOrNull { shown -> tabNames.any { shown.id.contains(it, true) || shown.title.contains(it, true) } }
        val listed = tab?.let(::countOn) ?: 0
        val hidden = rows.isEmpty() && listed > 0
        val json = buildJsonObject {
            put("group", group)
            put("tab", tab?.id ?: "")
            put("count", if (hidden) listed else rows.size)
            put("truncated", rows.size > max)
            put("problems", buildJsonArray { rows.take(max).forEach { add(row(it)) } })
            if (hidden) put("unread", unread)
        }
        return Report(json, tab?.id)
    }

    private fun countOn(tab: ProblemsViewAccess.Tab): Int =
        COUNT.find(StringUtil.removeHtmlTags(tab.title))?.groupValues?.get(1)?.toIntOrNull() ?: 0

    private fun row(problem: ProblemsViewAccess.Entry): JsonObject = buildJsonObject {
        put("text", problem.text)
        put("group", problem.group ?: "")
        put("description", problem.description ?: "")
    }

    private companion object {
        val COUNT = Regex("(\\d+)\\s*$")
    }
}

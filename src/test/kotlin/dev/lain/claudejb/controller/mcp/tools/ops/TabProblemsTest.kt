package dev.lain.claudejb.controller.mcp.tools.ops

import dev.lain.claudejb.controller.mcp.tools.code.ProblemsViewAccess
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class TabProblemsTest {

    private val vulnerable = TabProblems("Vulnerab", listOf("Vulnerab", "Security"), HINT)

    private fun entry(group: String) = ProblemsViewAccess.Entry(null, -1, "lib 1.0", group, "CVE-1")

    private fun count(json: JsonObject): Int = (json.getValue("count") as JsonPrimitive).int

    @Test
    fun `the rows of the group come back under the tab that holds them`() {
        val tabs = listOf(ProblemsViewAccess.Tab("VULN", "Vulnerable Dependencies"))
        val report = vulnerable.report(listOf(entry("Vulnerable dependency"), entry("Kotlin")), tabs, 10)
        assertEquals("VULN", report.tabId)
        assertEquals(1, count(report.json))
        assertEquals(1, (report.json.getValue("problems") as JsonArray).size)
        assertNull(report.json["unread"])
    }

    @Test
    fun `a tab that lists findings the IDE does not hand over is never answered as zero`() {
        val tabs = listOf(
            ProblemsViewAccess.Tab("CurrentFile", "File"),
            ProblemsViewAccess.Tab("SECURITY_PROBLEMS_TAB", "<html>Security <font color='gray'>10</font></html>"),
        )
        val report = vulnerable.report(emptyList(), tabs, 10)
        assertEquals("SECURITY_PROBLEMS_TAB", report.tabId)
        assertEquals(10, count(report.json))
        assertEquals(HINT, (report.json.getValue("unread") as JsonPrimitive).contentOrNull)
    }

    @Test
    fun `a tab with nothing listed answers zero and gives no hint`() {
        val report = vulnerable.report(emptyList(), listOf(ProblemsViewAccess.Tab("SECURITY_PROBLEMS_TAB", "Security")), 10)
        assertEquals(0, count(report.json))
        assertNull(report.json["unread"])
    }

    private companion object {
        const val HINT = "read them elsewhere"
    }
}

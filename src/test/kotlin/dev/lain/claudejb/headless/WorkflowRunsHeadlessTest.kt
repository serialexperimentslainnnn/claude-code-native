package dev.lain.claudejb.headless

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.lain.claudejb.controller.mcp.tools.vcs.GitHubAccess
import dev.lain.claudejb.controller.mcp.tools.vcs.ReleaseTools
import dev.lain.claudejb.model.mcp.ToolArgs
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.lang.reflect.Proxy

class WorkflowRunsHeadlessTest : BasePlatformTestCase() {

    private val asked = mutableListOf<String>()

    private fun gitHubAnswering(answer: Any?): GitHubAccess =
        Proxy.newProxyInstance(GitHubAccess::class.java.classLoader, arrayOf(GitHubAccess::class.java)) { _, method, args ->
            check(method.name == "getJson") { "workflow_runs called ${method.name}" }
            asked += args[0] as String
            answer
        } as GitHubAccess

    private fun workflowRuns(answer: Any?): String = runBlocking {
        val tool = ReleaseTools(project) { gitHubAnswering(answer) }.domain().tools.single { it.spec == ReleaseTools.WORKFLOW_RUNS }
        tool.run(ToolArgs(buildJsonObject { put("branch", "develop") })).text
    }

    fun `test the runs GitHub lists come back as rows, asked for one branch`() {
        val run = mapOf("id" to 7, "name" to "CodeQL", "head_branch" to "develop", "status" to "completed", "conclusion" to "success")
        val text = workflowRuns(mapOf("total_count" to 1, "workflow_runs" to listOf(run)))
        assertTrue(text, "count: 1" in text)
        assertTrue(text, "CodeQL" in text)
        assertEquals(listOf("/actions/runs?per_page=20&branch=develop"), asked)
    }

    fun `test a branch with no runs is an empty list`() {
        val text = workflowRuns(mapOf("total_count" to 0, "workflow_runs" to emptyList<Any>()))
        assertTrue(text, "count: 0" in text)
    }
}

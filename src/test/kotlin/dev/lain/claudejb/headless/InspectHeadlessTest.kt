package dev.lain.claudejb.headless

import com.intellij.codeInspection.GlobalInspectionContext
import com.intellij.codeInspection.GlobalSimpleInspectionTool
import com.intellij.codeInspection.InspectionManager
import com.intellij.codeInspection.ProblemDescriptionsProcessor
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.codeInspection.ex.GlobalInspectionContextBase
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.psi.PsiFile
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.lain.claudejb.controller.mcp.tools.code.InspectTools
import dev.lain.claudejb.model.mcp.ToolArgs
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.nio.file.Files
import java.nio.file.Path

class InspectHeadlessTest : BasePlatformTestCase() {

    private class NeedsDaemonProgress : GlobalSimpleInspectionTool() {

        override fun getShortName(): String = ID

        override fun getDisplayName(): String = ID

        override fun getGroupDisplayName(): String = "Test"

        override fun checkFile(
            psiFile: PsiFile,
            manager: InspectionManager,
            problemsHolder: ProblemsHolder,
            globalContext: GlobalInspectionContext,
            problemDescriptionsProcessor: ProblemDescriptionsProcessor,
        ) {
            GlobalInspectionContextBase.assertUnderDaemonProgress()
            ranUnderDaemonProgress = true
        }
    }

    override fun runInDispatchThread(): Boolean = false

    fun `test inspect runs an inspection that must run under the daemon's progress`() {
        val file = Files.createDirectories(Path.of(project.basePath!!)).resolve("inspected.txt")
        Files.writeString(file, "one line\n")
        try {
            assertNotNull(LocalFileSystem.getInstance().refreshAndFindFileByNioFile(file))
            myFixture.enableInspections(NeedsDaemonProgress())
            val tool = InspectTools(project).domain().tools.single { it.spec.name == "inspect" }
            val args = buildJsonObject {
                put("path", file.toString())
                put("inspection", ID)
            }
            val answer = runBlocking { tool.run(ToolArgs(args)) }
            assertFalse(answer.text, answer.isError)
            assertTrue(answer.text, ranUnderDaemonProgress)
        } finally {
            Files.deleteIfExists(file)
        }
    }

    private companion object {
        const val ID = "NeedsDaemonProgress"

        @Volatile
        var ranUnderDaemonProgress = false
    }
}

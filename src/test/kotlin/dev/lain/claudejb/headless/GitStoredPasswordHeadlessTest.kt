package dev.lain.claudejb.headless

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.serviceOrNull
import com.intellij.openapi.project.Project
import com.intellij.testFramework.ExtensionTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.util.AuthData
import dev.lain.claudejb.controller.git.GitCredentials
import git4idea.remote.GitHttpAuthDataProvider

class GitStoredPasswordHeadlessTest : BasePlatformTestCase() {

    private class Provider(private val silent: Boolean, private val known: String, private val password: String?) : GitHttpAuthDataProvider {
        val asked = ArrayList<String>()

        override fun isSilent(): Boolean = silent

        override fun getAuthData(project: Project, url: String): AuthData? {
            asked += url
            return if (url == known) AuthData("octocat", password) else null
        }
    }

    private fun git(): GitCredentials =
        ApplicationManager.getApplication().serviceOrNull<GitCredentials>() ?: error("the Git module did not load")

    private fun providers(vararg providers: Provider) {
        ExtensionTestUtil.maskExtensions(GitHttpAuthDataProvider.EP_NAME, providers.toList(), testRootDisposable)
    }

    fun `test the password comes from a silent provider that knows the URL`() {
        providers(Provider(silent = true, known = OTHER, password = "other"), Provider(silent = true, known = GITHUB, password = "stored"))
        assertEquals("stored", git().storedPassword(project, GITHUB))
    }

    fun `test a provider that may prompt is never asked`() {
        val prompting = Provider(silent = false, known = GITHUB, password = "typed")
        providers(prompting)
        assertNull(git().storedPassword(project, GITHUB))
        assertEquals(emptyList<String>(), prompting.asked)
    }

    fun `test no password is known for a URL no provider holds, or one held without a password`() {
        providers(Provider(silent = true, known = GITHUB, password = null))
        assertNull(git().storedPassword(project, GITHUB))
        assertNull(git().storedPassword(project, OTHER))
    }

    private companion object {
        const val GITHUB = "https://github.com"
        const val OTHER = "https://git.example.org"
    }
}

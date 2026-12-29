package dev.lain.claudejb.controller.process.lumo

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.CapturingProcessHandler
import java.io.File
import java.nio.charset.StandardCharsets

object LumoAuth {

    data class Account(val signedIn: Boolean, val email: String)

    private const val TTL_MS = 60_000L

    private const val TIMEOUT_MS = 15_000

    private val EMAIL = Regex("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+")

    private val SIGNED_OUT = listOf("not logged in", "not signed in", "no session", "logged out", "lumo login", "lumo auth login")

    @Volatile
    private var cached: Account? = null

    @Volatile
    private var checkedAt = 0L

    fun account(binary: File, env: Map<String, String>, fresh: Boolean = false): Account {
        val now = System.currentTimeMillis()
        if (!fresh) cached?.takeIf { now - checkedAt < TTL_MS }?.let { return it }
        return whoami(binary, env).also {
            cached = it
            checkedAt = now
        }
    }

    fun cachedEmail(): String = cached?.email.orEmpty()

    fun invalidate() {
        checkedAt = 0
    }

    fun signOut(binary: File, env: Map<String, String>): Boolean {
        val ok = run(binary, env, "logout")?.exitCode == 0
        cached = Account(signedIn = false, email = "")
        checkedAt = 0
        return ok
    }

    private fun whoami(binary: File, env: Map<String, String>): Account {
        val output = run(binary, env, "whoami") ?: return Account(signedIn = false, email = "")
        val text = output.stdout + output.stderr
        val lower = text.lowercase()
        val signedIn = !output.isTimeout && output.exitCode == 0 && SIGNED_OUT.none { it in lower }
        return Account(signedIn, if (signedIn) EMAIL.find(text)?.value.orEmpty() else "")
    }

    private fun run(binary: File, env: Map<String, String>, command: String) = runCatching {
        val cmd = GeneralCommandLine(binary.absolutePath, command)
            .withCharset(StandardCharsets.UTF_8)
            .withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE)
            .withEnvironment(env)
        CapturingProcessHandler(cmd).runProcess(TIMEOUT_MS)
    }.getOrNull()
}

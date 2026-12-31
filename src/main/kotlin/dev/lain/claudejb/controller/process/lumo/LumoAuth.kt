package dev.lain.claudejb.controller.process.lumo

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.CapturingProcessHandler
import dev.lain.claudejb.model.settings.LumoLogin
import java.io.File
import java.nio.charset.StandardCharsets

internal class LumoAuth(private val logout: (File, Map<String, String>) -> Boolean = ::runLogout) {

    fun signOut(binary: File?, env: Map<String, String>): Boolean {
        val home = LumoVault.home(env)
        home?.let(LumoVault::harvest)
        val vaulted = LumoLogin.read()?.let { revoke(binary, env, it) } ?: true
        val onDisk = home == null || !LumoVault.hasSession(home) || abandon(binary, LumoVault.accountOnly(env))
        home?.let(LumoVault::forget)
        LumoLogin.clear()
        return vaulted && onDisk
    }

    fun abandon(binary: File?, env: Map<String, String>): Boolean = binary != null && logout(binary, env)

    private fun revoke(binary: File?, env: Map<String, String>, login: LumoLogin.Files): Boolean {
        val home = LumoVault.privateHome()
        return try {
            runCatching { LumoVault.plant(home, login) }.isSuccess && abandon(binary, LumoVault.isolated(env, home))
        } finally {
            LumoVault.discard(home)
        }
    }

    companion object {

        private const val TIMEOUT_MS = 15_000

        private val UNCONFIRMED = listOf("couldn't", "couldn’t", "not signed in")

        internal fun confirmed(exitCode: Int, output: String): Boolean {
            val text = output.lowercase()
            return exitCode == 0 && UNCONFIRMED.none { it in text }
        }

        private fun runLogout(binary: File, env: Map<String, String>): Boolean = runCatching {
            val cmd = GeneralCommandLine(binary.absolutePath, "logout")
                .withCharset(StandardCharsets.UTF_8)
                .withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.NONE)
                .withEnvironment(env)
            val output = CapturingProcessHandler(cmd).runProcess(TIMEOUT_MS)
            !output.isTimeout && confirmed(output.exitCode, output.stdout + output.stderr)
        }.getOrDefault(false)
    }
}

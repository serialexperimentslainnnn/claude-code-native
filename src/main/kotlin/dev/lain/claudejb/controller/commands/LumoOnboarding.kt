package dev.lain.claudejb.controller.commands

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import dev.lain.claudejb.controller.process.BinaryInstall
import dev.lain.claudejb.controller.process.TerminalLauncher
import dev.lain.claudejb.controller.process.lumo.LumoAuth
import dev.lain.claudejb.controller.process.lumo.LumoBinaryLocator
import dev.lain.claudejb.controller.process.lumo.LumoInstall
import dev.lain.claudejb.controller.session.ClaudeSession
import dev.lain.claudejb.model.bridge.JcefBridge
import dev.lain.claudejb.model.bridge.Msg
import dev.lain.claudejb.model.settings.ClaudeSettings
import dev.lain.claudejb.model.settings.LumoPrefs
import dev.lain.claudejb.model.settings.Provider
import dev.lain.claudejb.model.settings.env.resolveEnv
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

internal class LumoOnboarding(
    private val project: Project,
    private val session: ClaudeSession,
    private val exec: (String) -> Unit,
) {

    private val settings: ClaudeSettings get() = ClaudeSettings.getInstance(project)

    private val signIn = LumoSignIn(project, ::authState) { finish(proton = true) }

    fun handle(m: Msg.Onboarding) {
        when (m) {
            is Msg.InstallLumo -> install(m.method)
            is Msg.SetLumoPath -> usePath(m.path)
            Msg.LoginLumo -> signIn()
            is Msg.UseLumoKey -> useKey(m.key)
            else -> Unit
        }
    }

    private fun install(methodId: String) {
        val method = LumoInstall.method(methodId) ?: return
        val launched = TerminalLauncher.isAvailable() &&
            TerminalLauncher.openAndRunCommand(project, method.argv, "Install Lumo Code")
        if (!launched) bootError("The IDE terminal is unavailable — run this in a shell:  ${method.display}")
    }

    private fun usePath(rawPath: String) {
        ApplicationManager.getApplication().executeOnPooledThread {
            val verdict = LumoInstall.validate(rawPath)
            ApplicationManager.getApplication().invokeLater {
                when (verdict) {
                    is BinaryInstall.Validation.Ok -> {
                        LumoPrefs.path = verdict.binary.absolutePath
                        session.start()
                    }

                    is BinaryInstall.Validation.Invalid -> bootError(verdict.reason)
                }
            }
        }
    }

    private fun signIn() {
        val binary = LumoBinaryLocator.locate(settings.lumoPath) ?: return authState("error", null, NOT_INSTALLED)
        signIn.start(binary)
    }

    private fun useKey(key: String) {
        val trimmed = key.trim()
        if (trimmed.isEmpty()) return authState("error", null, "Enter a Lumo API key first.")
        settings.setProviderApiKey(Provider.LUMO, trimmed)
        finish(proton = false)
    }

    private fun finish(proton: Boolean) {
        signIn.cancel()
        if (proton) settings.setProviderApiKey(Provider.LUMO, "")
        authState("idle", null, null)
        session.lifecycle.dismissLoginCard()
        session.restart()
    }

    fun signOut(done: (revoked: Boolean) -> Unit) {
        signIn.cancel()
        session.stop()
        ApplicationManager.getApplication().executeOnPooledThread {
            val env = System.getenv() + settings.resolveEnv(Provider.LUMO)
            val revoked = LumoAuth().signOut(LumoBinaryLocator.locate(settings.lumoPath), env)
            settings.setProviderApiKey(Provider.LUMO, "")
            ApplicationManager.getApplication().invokeLater {
                done(revoked)
                session.start()
            }
        }
    }

    fun cancel() = signIn.cancel()

    private fun authState(step: String, url: String?, message: String?) {
        val payload = buildJsonObject {
            put("step", JsonPrimitive(step))
            url?.let { put("url", JsonPrimitive(it)) }
            message?.let { put("message", JsonPrimitive(it)) }
        }
        exec("window.cc.lumoAuthState && window.cc.lumoAuthState($payload)")
    }

    private fun bootError(message: String) {
        exec("window.cc.lumoBootError && window.cc.lumoBootError(" + JcefBridge.jsString(message) + ")")
    }

    private companion object {
        const val NOT_INSTALLED = "Lumo Code is not installed yet. Install it first, then sign in."
    }
}

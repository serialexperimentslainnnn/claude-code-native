package dev.lain.claudejb.controller.commands

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import dev.lain.claudejb.controller.process.TerminalLauncher
import dev.lain.claudejb.controller.process.auth.ClaudeLoginFlow
import dev.lain.claudejb.controller.process.auth.LoginOutputParser
import dev.lain.claudejb.controller.process.lumo.LumoAuth
import dev.lain.claudejb.model.settings.ClaudeSettings
import dev.lain.claudejb.model.settings.env.resolveEnv
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.swing.Timer

internal class LumoSignIn(
    private val project: Project,
    private val state: (step: String, url: String?, message: String?) -> Unit,
    private val signedIn: () -> Unit,
) {

    private val attempt = AtomicInteger()

    private val probing = AtomicBoolean(false)

    @Volatile private var flow: ClaudeLoginFlow? = null

    private var watch: Timer? = null

    private var deadline = 0L

    fun start(binary: File) {
        cancel()
        val gen = attempt.get()
        state("waiting", null, null)
        ApplicationManager.getApplication().executeOnPooledThread {
            val next = ClaudeLoginFlow(
                binary.absolutePath,
                project.basePath,
                System.getenv() + env(),
                args = LOGIN_ARGS,
                findUrl = LoginOutputParser::extractAnyUrl,
            )
            val started = next.start(listener(binary, gen))
            ui {
                when {
                    gen != attempt.get() -> next.cancel()
                    started -> flow = next
                    else -> terminal(binary, gen)
                }
            }
        }
    }

    fun submitCode(code: String) {
        flow?.submitCode(code)
    }

    fun cancel() {
        attempt.incrementAndGet()
        flow?.cancel()
        flow = null
        watch?.stop()
        watch = null
    }

    private fun listener(binary: File, gen: Int) = object : ClaudeLoginFlow.Listener {
        override fun onAuthUrl(url: String) = ui { if (gen == attempt.get()) state("url", url, null) }

        override fun onCodeRequested() = ui { if (gen == attempt.get()) state("code", null, null) }

        override fun onResult(success: Boolean, message: String) {
            if (gen == attempt.get()) verify(binary, gen, if (success) NOT_CONFIRMED else message)
        }
    }

    private fun verify(binary: File, gen: Int, failure: String) {
        val ok = LumoAuth.account(binary, env(), fresh = true).signedIn
        ui {
            if (gen != attempt.get()) return@ui
            flow = null
            if (ok) signedIn() else state("error", null, failure)
        }
    }

    private fun terminal(binary: File, gen: Int) {
        val opened = TerminalLauncher.isAvailable() &&
            TerminalLauncher.openAndRunCommand(project, listOf(binary.absolutePath) + LOGIN_ARGS, "lumo auth login")
        if (!opened) return state("error", null, NO_TERMINAL)
        deadline = System.currentTimeMillis() + LOGIN_WINDOW_MS
        watch = Timer(POLL_MS) { poll(binary, gen) }.apply {
            isRepeats = true
            start()
        }
    }

    private fun poll(binary: File, gen: Int) {
        if (System.currentTimeMillis() > deadline) {
            cancel()
            state("error", null, TIMED_OUT)
            return
        }
        if (!probing.compareAndSet(false, true)) return
        ApplicationManager.getApplication().executeOnPooledThread {
            val ok = try {
                LumoAuth.account(binary, env(), fresh = true).signedIn
            } finally {
                probing.set(false)
            }
            if (ok) ui { if (gen == attempt.get()) signedIn() }
        }
    }

    private fun env(): Map<String, String> = ClaudeSettings.getInstance(project).resolveEnv()

    private fun ui(task: () -> Unit) = ApplicationManager.getApplication().invokeLater(task)

    private companion object {
        val LOGIN_ARGS = listOf("auth", "login")
        const val POLL_MS = 3_000
        const val LOGIN_WINDOW_MS = 5 * 60_000L
        const val NOT_CONFIRMED = "Lumo did not confirm the sign-in. Try again."
        const val NO_TERMINAL = "Could not start `lumo auth login`. Run it in a shell, then press Try again."
        const val TIMED_OUT = "No Proton sign-in arrived. Finish it in the browser, or try again."
    }
}

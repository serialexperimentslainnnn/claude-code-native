package dev.lain.claudejb.controller.commands

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import dev.lain.claudejb.controller.process.auth.ClaudeLoginFlow
import dev.lain.claudejb.controller.process.auth.LoginOutputParser
import dev.lain.claudejb.controller.process.lumo.LumoAuth
import dev.lain.claudejb.controller.process.lumo.LumoVault
import dev.lain.claudejb.controller.process.lumo.LumoVault.Harvest
import dev.lain.claudejb.model.settings.ClaudeSettings
import dev.lain.claudejb.model.settings.Provider
import dev.lain.claudejb.model.settings.env.resolveEnv
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

internal class LumoSignIn(
    private val environment: () -> Map<String, String>,
    private val state: (step: String, url: String?, message: String?) -> Unit,
    private val signedIn: () -> Unit,
    private val spawn: (List<String>, Map<String, String>, String?) -> Process = ClaudeLoginFlow::spawnPty,
    private val auth: LumoAuth = LumoAuth(),
) {

    constructor(project: Project, state: (String, String?, String?) -> Unit, signedIn: () -> Unit) :
        this({ System.getenv() + ClaudeSettings.getInstance(project).resolveEnv(Provider.LUMO) }, state, signedIn)

    private val attempt = AtomicInteger()

    private var current: Attempt? = null

    fun start(binary: File) {
        cancel()
        val gen = attempt.get()
        state("waiting", null, null)
        pooled {
            val next = runCatching { Attempt(binary, gen) }.getOrNull()
            val started = next?.start() == true
            ui {
                when {
                    gen != attempt.get() -> next?.abandon()

                    started -> current = next

                    else -> {
                        next?.abandon()
                        state("error", null, NOT_STARTED)
                    }
                }
            }
        }
    }

    fun cancel() {
        attempt.incrementAndGet()
        current?.abandon()
        current = null
    }

    private inner class Attempt(private val binary: File, private val gen: Int) : ClaudeLoginFlow.Listener {

        private val home = LumoVault.privateHome()

        private val env = LumoVault.isolated(environment(), home)

        @Volatile private var process: Process? = null

        private val flow = ClaudeLoginFlow(
            binary.absolutePath,
            home.absolutePath,
            env,
            args = LOGIN_ARGS,
            spawn = { command, vars, cwd -> spawn(command, vars, cwd).also { process = it } },
            findUrl = ::loginUrl,
        )

        fun start(): Boolean = flow.start(this)

        fun abandon() {
            flow.cancel()
            pooled {
                process?.let { if (!it.waitFor(EXIT_GRACE_S, TimeUnit.SECONDS)) it.destroyForcibly() }
                close()
            }
        }

        override fun onAuthUrl(url: String) = tell { state("url", url, null) }

        override fun onCodeRequested() = Unit

        override fun onResult(success: Boolean, message: String) {
            if (gen != attempt.get()) return
            tell { state("saving", null, null) }
            val outcome = LumoVault.harvest(home)
            close()
            tell {
                current = null
                when (outcome) {
                    Harvest.TAKEN -> signedIn()
                    Harvest.NO_KEY -> state("error", null, NO_KEY)
                    Harvest.REFUSED -> state("error", null, NOT_STORED)
                    Harvest.NOTHING -> state("error", null, if (success) NOT_CONFIRMED else message)
                }
            }
        }

        private fun close() {
            if (LumoVault.hasSession(home)) auth.abandon(binary, env)
            LumoVault.discard(home)
        }

        private fun tell(task: () -> Unit) = ui { if (gen == attempt.get()) task() }
    }

    private fun pooled(task: () -> Unit) {
        ApplicationManager.getApplication().executeOnPooledThread(task)
    }

    private fun ui(task: () -> Unit) = ApplicationManager.getApplication().invokeLater(task)

    companion object {

        internal val LOGIN_ARGS = listOf("login", "--no-browser")

        private const val EXIT_GRACE_S = 5L

        private const val NOT_STARTED = "Could not start `lumo login`. Check the Lumo Code path in Settings, then try again."

        private const val NOT_CONFIRMED = "Lumo did not confirm the sign-in. Try again."

        private const val NO_KEY = "Proton signed you in but issued no key for this machine. Use a Lumo API key instead."

        private const val NOT_STORED =
            "The IDE's password safe did not keep the sign-in, so it was discarded. Check the password safe, then try again."

        private val COMPLETE_URL = Regex("https://[^\\s\"'<>]+(?=\\s)")

        internal fun loginUrl(text: String): String? = COMPLETE_URL.find(LoginOutputParser.stripAnsi(text))?.value
    }
}

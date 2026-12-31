package dev.lain.claudejb.controller.process.lumo

import com.intellij.openapi.application.ApplicationManager
import dev.lain.claudejb.model.settings.LumoBackend
import dev.lain.claudejb.model.settings.LumoLogin
import dev.lain.claudejb.model.settings.Provider
import dev.lain.claudejb.util.thisLogger
import org.jetbrains.annotations.TestOnly
import java.io.File
import java.nio.file.Files

internal object LumoVault {

    enum class Harvest { TAKEN, NOTHING, NO_KEY, REFUSED }

    const val HOME_ENV = "LUMO_HOME"

    private const val STORE_ENV = "LUMO_CREDENTIALS"

    private const val CREDENTIALS = "credentials.json"

    private const val ACCOUNT = "account.json"

    private const val PRIVATE_HOME = "claudejb-lumo-home"

    private const val MAX_WIPE_BYTES = 64L * 1024

    private val log = thisLogger()

    @TestOnly
    @Volatile
    internal var homeOverride: File? = null

    fun home(env: Map<String, String>): File? {
        homeOverride?.let { return it }
        if (ApplicationManager.getApplication()?.isUnitTestMode != false) return null
        val chosen = (env[HOME_ENV] ?: System.getenv(HOME_ENV)).orEmpty()
        return if (chosen.isNotBlank()) File(chosen) else File(System.getProperty("user.home").orEmpty(), ".lumo")
    }

    fun hasSession(home: File): Boolean = File(home, CREDENTIALS).isFile || File(home, ACCOUNT).isFile

    @Synchronized
    fun harvest(home: File): Harvest {
        val credentials = read(File(home, CREDENTIALS)) ?: return Harvest.NOTHING
        if (LumoLogin.keyIn(credentials) == null) return Harvest.NO_KEY
        if (!LumoLogin.store(LumoLogin.Files(credentials, read(File(home, ACCOUNT)).orEmpty()))) return Harvest.REFUSED
        forget(home)
        return Harvest.TAKEN
    }

    fun forget(home: File) {
        wipe(File(home, CREDENTIALS))
        wipe(File(home, ACCOUNT))
    }

    fun privateHome(): File = Files.createTempDirectory(PRIVATE_HOME).toFile()

    fun discard(home: File) {
        if (!home.name.startsWith(PRIVATE_HOME)) return
        forget(home)
        home.listFiles().orEmpty().forEach { file -> file.delete() }
        if (!home.delete()) log.warn("a temporary Lumo home without credentials stays in the temporary folder")
    }

    fun plant(home: File, files: LumoLogin.Files) {
        write(File(home, CREDENTIALS), files.credentials)
        if (files.account.isNotBlank()) write(File(home, ACCOUNT), files.account)
    }

    fun isolated(env: Map<String, String>, home: File): Map<String, String> =
        accountOnly(env) + mapOf(HOME_ENV to home.absolutePath, STORE_ENV to "file")

    fun accountOnly(env: Map<String, String>): Map<String, String> =
        env - setOf(Provider.LUMO_API_KEY, LumoBackend.PROVIDER_ENV)

    private fun read(file: File): String? {
        if (!file.isFile) return null
        return runCatching { file.readText() }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun write(file: File, text: String) {
        check(file.createNewFile()) { "the planted Lumo credential already exists" }
        val ownerOnly = file.setReadable(false, false) && file.setWritable(false, false) &&
            file.setReadable(true, true) && file.setWritable(true, true)
        check(ownerOnly) { "could not make the planted Lumo credential owner-only" }
        file.writeText(text)
    }

    private fun wipe(file: File) {
        if (!file.isFile) return
        runCatching {
            file.writeText(" ".repeat(file.length().coerceAtMost(MAX_WIPE_BYTES).toInt()))
            check(file.delete())
        }.onFailure { log.warn("could not remove a Lumo credential file", it) }
    }
}

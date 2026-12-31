package dev.lain.claudejb.controller.process.lumo

import com.intellij.execution.configurations.PathEnvironmentVariableUtil
import com.intellij.openapi.util.SystemInfo
import java.io.File

object LumoBinaryLocator {

    private const val INSTALL_DIR = "LUMO_INSTALL_DIR"

    private val home: String get() = System.getProperty("user.home").orEmpty()

    val executableName: String get() = if (SystemInfo.isWindows) "lumo.exe" else "lumo"

    private val typicalDirs: List<String>
        get() = if (SystemInfo.isWindows) {
            listOfNotNull(System.getenv("LOCALAPPDATA")?.let { "$it\\Programs\\lumo" }, "$home\\.local\\bin")
        } else {
            listOf("$home/.local/bin", "/usr/local/bin", "/opt/homebrew/bin", "/usr/bin")
        }

    private class Located(val override: String, val file: File)

    @Volatile private var located: Located? = null

    fun locate(override: String? = null): File? {
        val key = override.orEmpty()
        located?.takeIf { it.override == key && runnable(it.file) }?.let { return it.file }
        return scan(override).also { found -> located = found?.let { Located(key, it) } }
    }

    private fun scan(override: String?): File? {
        override?.takeIf { it.isNotBlank() }?.let { path -> File(path).takeIf(::runnable)?.let { return it } }
        val dirs = listOfNotNull(System.getenv(INSTALL_DIR)?.takeIf { it.isNotBlank() }) + typicalDirs
        return onPath() ?: dirs.map { File(it, executableName) }.firstOrNull(::runnable)
    }

    fun inside(fileOrDir: File): File = if (fileOrDir.isDirectory) File(fileOrDir, executableName) else fileOrDir

    private fun onPath(): File? {
        val value = PathEnvironmentVariableUtil.getPathVariableValue() ?: return null
        return PathEnvironmentVariableUtil.getPathDirs(value).asSequence().map { File(it, executableName) }
            .firstOrNull(::runnable)
    }

    private fun runnable(file: File): Boolean = file.isFile && (SystemInfo.isWindows || file.canExecute())
}

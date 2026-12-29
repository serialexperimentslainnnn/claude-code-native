package dev.lain.claudejb.controller.process.lumo

import com.intellij.execution.configurations.PathEnvironmentVariableUtil
import com.intellij.openapi.util.SystemInfo
import java.io.File

object LumoBinaryLocator {

    private val home: String get() = System.getProperty("user.home").orEmpty()

    val executableName: String get() = if (SystemInfo.isWindows) "lumo.exe" else "lumo"

    private val typicalDirs: List<String>
        get() = if (SystemInfo.isWindows) {
            listOfNotNull(System.getenv("LOCALAPPDATA")?.let { "$it\\Programs\\lumo" }, "$home\\.local\\bin")
        } else {
            listOf("$home/.local/bin", "/usr/local/bin", "/opt/homebrew/bin", "/usr/bin")
        }

    fun locate(override: String? = null): File? {
        override?.takeIf { it.isNotBlank() }?.let { path -> File(path).takeIf(::runnable)?.let { return it } }
        return onPath() ?: typicalDirs.map { File(it, executableName) }.firstOrNull(::runnable)
    }

    fun inside(fileOrDir: File): File = if (fileOrDir.isDirectory) File(fileOrDir, executableName) else fileOrDir

    private fun onPath(): File? {
        val value = PathEnvironmentVariableUtil.getPathVariableValue() ?: return null
        return PathEnvironmentVariableUtil.getPathDirs(value).asSequence().map { File(it, executableName) }
            .firstOrNull(::runnable)
    }

    private fun runnable(file: File): Boolean = file.isFile && (SystemInfo.isWindows || file.canExecute())
}

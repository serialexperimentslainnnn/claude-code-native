package dev.lain.claudejb.controller.process.lumo

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.CapturingProcessHandler
import com.intellij.openapi.util.SystemInfo
import dev.lain.claudejb.controller.process.BinaryInstall
import java.io.File

object LumoInstall {

    private const val UNIX = "curl -fsSL https://lumo.protondownload.com/code/latest/install.sh | sh"

    private const val WINDOWS = "irm https://lumo.protondownload.com/code/latest/install.ps1 | iex"

    private const val PROBE_TIMEOUT_MS = 15_000

    fun methods(): List<BinaryInstall.Method> = listOf(
        if (SystemInfo.isWindows) {
            BinaryInstall.Method(
                id = "lumo-ps1",
                label = "Install Lumo Code via PowerShell",
                display = WINDOWS,
                argv = listOf("powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-Command", WINDOWS),
                shell = "PowerShell",
            )
        } else {
            BinaryInstall.Method(
                id = "lumo-sh",
                label = "Install Lumo Code via the official script",
                display = UNIX,
                argv = listOf("/bin/sh", "-lc", UNIX),
                shell = "sh",
            )
        },
    )

    fun method(id: String): BinaryInstall.Method? = methods().firstOrNull { it.id == id }

    fun validate(rawPath: String): BinaryInstall.Validation {
        val trimmed = rawPath.trim().removeSurrounding("\"")
        if (trimmed.isBlank()) return BinaryInstall.Validation.Invalid("Enter a path first.")
        val file = LumoBinaryLocator.inside(File(trimmed))
        if (!file.isFile) return BinaryInstall.Validation.Invalid("That file does not exist.")
        if (!SystemInfo.isWindows && !file.canExecute()) {
            return BinaryInstall.Validation.Invalid("That file is not executable (chmod +x?).")
        }
        val output = runCatching {
            val cmd = GeneralCommandLine(file.absolutePath, "--version")
                .withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE)
            CapturingProcessHandler(cmd).runProcess(PROBE_TIMEOUT_MS)
        }.getOrElse { return BinaryInstall.Validation.Invalid("Could not run it: ${it.message}") }
        if (output.isTimeout) return BinaryInstall.Validation.Invalid("It did not answer --version within 15s.")
        val text = (output.stdout + output.stderr).trim()
        if (!text.contains("lumo", ignoreCase = true)) {
            return BinaryInstall.Validation.Invalid("That runs, but it isn't Lumo Code.")
        }
        return BinaryInstall.Validation.Ok(file, text.lineSequence().first().trim())
    }
}

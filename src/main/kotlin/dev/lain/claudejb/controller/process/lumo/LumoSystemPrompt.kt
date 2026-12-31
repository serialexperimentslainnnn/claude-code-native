package dev.lain.claudejb.controller.process.lumo

import com.intellij.openapi.application.PathManager
import dev.lain.claudejb.controller.process.BinaryInstall
import dev.lain.claudejb.util.thisLogger
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import java.util.concurrent.ConcurrentHashMap

object LumoSystemPrompt {

    private val log = thisLogger()

    private val FIRST_TO_TAKE_A_FILE = listOf(0, 6, 10)

    private val VERSION = Regex("(\\d+)\\.(\\d+)\\.(\\d+)")

    private const val DIGEST_CHARS = 16

    private val probed = ConcurrentHashMap<String, Boolean>()

    fun file(binary: File, text: String, dir: Path = home()): File? {
        if (text.isBlank() || !takesAFile(binary)) return null
        return runCatching { write(dir, text) }
            .onFailure { log.warn("Lumo's system prompt file could not be written; it goes with the first message instead", it) }
            .getOrNull()
    }

    fun takesAFile(versionLine: String): Boolean {
        val found = VERSION.find(versionLine)?.groupValues?.drop(1)?.map(String::toInt) ?: return false
        val (have, need) = found.zip(FIRST_TO_TAKE_A_FILE).firstOrNull { it.first != it.second } ?: return true
        return have > need
    }

    fun write(dir: Path, text: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
        val file = dir.resolve("system-prompt-${HexFormat.of().formatHex(digest).take(DIGEST_CHARS)}.md")
        Files.createDirectories(dir)
        Files.writeString(file, text)
        return file.toFile()
    }

    private fun takesAFile(binary: File): Boolean =
        probed.computeIfAbsent("${binary.absolutePath}@${binary.lastModified()}") {
            (LumoInstall.validate(binary.absolutePath) as? BinaryInstall.Validation.Ok)?.let { takesAFile(it.version) } == true
        }

    private fun home(): Path = Path.of(PathManager.getSystemPath(), "claude-code-native", "lumo")
}

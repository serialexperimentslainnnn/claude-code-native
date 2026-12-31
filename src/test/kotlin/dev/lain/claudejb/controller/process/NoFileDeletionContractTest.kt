package dev.lain.claudejb.controller.process

import dev.lain.claudejb.controller.process.credentials.CredentialsVault
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class NoFileDeletionContractTest {

    private val recursive = listOf(
        "deleteRecursively",
        "FileUtil.delete(",
        "FileUtils.deleteDirectory",
        "FileUtils.forceDelete",
        "walkFileTree",
    )

    private val single = listOf(
        ".delete()",
        "deleteIfExists",
        "Files.delete(",
        "deleteOnExit",
    )

    private companion object {
        val ALLOWED = setOf(
            "CredentialsVault.kt",
            "LegacyProjectSettings.kt",
            "LegacySessionHistory.kt",
            "LumoVault.kt",
            "SettingsStore.kt",
            "SharedPluginFiles.kt",
            "SocketHome.kt",
        )
    }

    @Test
    fun `SocketHome only deletes inside the private directory it created`() {
        val home = ktFiles().first { it.name == "SocketHome.kt" }
        val allowed = Regex("""^(import |file\.deleteIfExists\(\)|runCatching \{ dir\.)""")
        val bad = hits(home, single).filterNot { (_, line) -> allowed.containsMatchIn(line) }
        assertTrue(bad.isEmpty()) {
            "SocketHome.kt may only remove its own token file and the entries of the socket directory it " +
                "created under the temp dir.\n" + bad.joinToString("\n") { "${home.name}:${it.first}: ${it.second}" }
        }
    }

    @Test
    fun `LumoVault only deletes the harvested login and the private home it created`() {
        val vault = ktFiles().first { it.name == "LumoVault.kt" }
        val allowed = setOf(
            "check(file.delete())",
            "home.listFiles().orEmpty().forEach { file -> file.delete() }",
        )
        val bad = hits(vault, single).filterNot { (_, line) -> line in allowed || line.startsWith("if (!home.delete())") }
        assertTrue(bad.isEmpty()) {
            "LumoVault.kt may only remove the two login files and its own temporary home.\n" +
                bad.joinToString("\n") { "${vault.name}:${it.first}: ${it.second}" }
        }
        val wiped = hits(vault, listOf("wipe(")).map { it.second }.filterNot { it.startsWith("private fun ") }
        assertEquals(listOf("wipe(File(home, CREDENTIALS))", "wipe(File(home, ACCOUNT))"), wiped)
        val discard = vault.readText().substringAfter("fun discard(home: File) {").trimStart()
        assertTrue(discard.startsWith("if (!home.name.startsWith(PRIVATE_HOME)) return")) {
            "discard() empties a directory, so the first thing it does is refuse any that privateHome() did not create."
        }
    }

    @Test
    fun `no source file deletes recursively`() {
        val offenders = ktFiles().flatMap { file ->
            hits(file, recursive).map { "${file.name}:${it.first}: ${it.second}" }
        }
        assertTrue(offenders.isEmpty()) {
            "Recursive deletion is banned in this codebase — it emptied a user's whole ~/.claude once, " +
                "through symlinks (see this test's KDoc). Remove it; do not \"fix\" it.\n" +
                offenders.joinToString("\n")
        }
    }

    @Test
    fun `only CredentialsVault deletes a file`() {
        val offenders = ktFiles().filterNot { it.name in ALLOWED }.flatMap { file ->
            hits(file, single).map { "${file.name}:${it.first}: ${it.second}" }
        }
        assertTrue(offenders.isEmpty()) {
            "Only ${ALLOWED.joinToString()} may delete a file, each for the one purpose documented there. " +
                "Everything else on the user's disk — conversations above all — is theirs.\n" +
                offenders.joinToString("\n")
        }
    }

    @Test
    fun `the one permitted deletion targets the credentials file and nothing else`() {
        val vault = ktFiles().first { it.name == "CredentialsVault.kt" }
        val bad = hits(vault, single).filterNot { (_, line) -> Regex("""\bfile\.delete\(\)""").containsMatchIn(line) }
        assertTrue(bad.isEmpty()) {
            "$ALLOWED may only delete the harvested credentials file (`file.delete()`, where `file` is " +
                "credentialsFile()).\n" + bad.joinToString("\n") { "${vault.name}:${it.first}: ${it.second}" }
        }
        assertTrue(vault.readText().contains("fun credentialsFile()")) {
            "$ALLOWED no longer resolves credentialsFile() — this contract is checking the wrong thing."
        }
    }

    private fun hits(file: File, needles: List<String>): List<Pair<Int, String>> =
        file.readLines().mapIndexedNotNull { index, raw ->
            val line = raw.trim()
            if (line.startsWith("*") || line.startsWith("//") || line.startsWith("/*")) return@mapIndexedNotNull null
            if (needles.any { it in line }) index + 1 to line else null
        }

    private fun ktFiles(): List<File> =
        sourceRoot().walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private fun sourceRoot(): File =
        sequenceOf(File("src/main/kotlin"), File("../src/main/kotlin"))
            .firstOrNull { it.isDirectory }
            ?: error("could not locate src/main/kotlin from ${File("").absolutePath}")
}

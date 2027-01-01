package dev.lain.claudejb.controller.process

import com.intellij.openapi.util.SystemInfo
import dev.lain.claudejb.controller.process.lumo.LumoBinaryLocator
import dev.lain.claudejb.controller.process.lumo.LumoInstall
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path

class LumoBinaryTest {

    private fun lumo(dir: File, says: String = "lumo 0.6.6"): File = File(dir.apply { mkdirs() }, "lumo").apply {
        writeText("#!/bin/sh\necho \"$says\"\n")
        setExecutable(true, false)
    }

    @Test
    fun `the chosen path is found, followed when it changes and dropped when it is gone`(@TempDir tmp: Path) {
        assumeFalse(SystemInfo.isWindows, "POSIX exec bit semantics")
        val first = lumo(File(tmp.toFile(), "a"))
        val second = lumo(File(tmp.toFile(), "b"))

        assertEquals(first, LumoBinaryLocator.locate(first.path))
        assertEquals(second, LumoBinaryLocator.locate(second.path))
        second.delete()
        assertNotEquals(second, LumoBinaryLocator.locate(second.path))
    }

    @Test
    fun `the installer is Proton's official script, over https`() {
        val method = LumoInstall.methods().single()
        assertTrue(method.display.contains("https://lumo.protondownload.com/code/latest/install."))
        assertEquals(method.display, method.argv.last())
        assertEquals(method, LumoInstall.method(method.id))
        assertNull(LumoInstall.method("nope"))
    }

    @Test
    fun `a path is accepted only when it answers as lumo, from the file or its directory`(@TempDir tmp: Path) {
        assumeFalse(SystemInfo.isWindows, "POSIX exec bit semantics")
        val real = lumo(File(tmp.toFile(), "real"))
        assertTrue(LumoInstall.validate(real.path) is BinaryInstall.Validation.Ok)
        assertTrue(LumoInstall.validate(real.parent) is BinaryInstall.Validation.Ok)

        val other = File(tmp.toFile(), "other").apply {
            writeText("#!/bin/sh\necho something else\n")
            setExecutable(true, false)
        }
        assertTrue(LumoInstall.validate(other.path) is BinaryInstall.Validation.Invalid)
        assertTrue(LumoInstall.validate("") is BinaryInstall.Validation.Invalid)
        assertTrue(LumoInstall.validate("/definitely/not/here") is BinaryInstall.Validation.Invalid)
    }
}

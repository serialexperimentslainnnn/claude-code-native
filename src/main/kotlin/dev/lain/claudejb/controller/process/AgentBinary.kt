package dev.lain.claudejb.controller.process

import dev.lain.claudejb.controller.process.lumo.LumoBinaryLocator
import dev.lain.claudejb.model.settings.ClaudeSettings
import dev.lain.claudejb.model.settings.LumoPrefs
import java.io.File

object AgentBinary {

    fun locate(settings: ClaudeSettings): File? =
        if (settings.provider.usesLumo) {
            LumoBinaryLocator.locate(settings.lumoPath)
        } else {
            ClaudeBinaryLocator.locate(
                settings.claudePath,
            )
        }

    fun remember(settings: ClaudeSettings, binary: File) {
        val path = binary.absolutePath
        when {
            settings.provider.usesLumo -> if (LumoPrefs.path != path) LumoPrefs.path = path
            settings.claudePath != path -> settings.update { it.claudePath = path }
        }
    }
}

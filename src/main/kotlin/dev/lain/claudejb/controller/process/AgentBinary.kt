package dev.lain.claudejb.controller.process

import dev.lain.claudejb.controller.process.lumo.LumoBinaryLocator
import dev.lain.claudejb.model.settings.ClaudeSettings
import dev.lain.claudejb.model.settings.LumoPrefs
import dev.lain.claudejb.model.settings.Provider
import java.io.File

object AgentBinary {

    fun locate(settings: ClaudeSettings, provider: Provider): File? =
        if (provider.usesLumo) {
            LumoBinaryLocator.locate(settings.lumoPath)
        } else {
            ClaudeBinaryLocator.locate(
                settings.claudePath,
            )
        }

    fun remember(settings: ClaudeSettings, provider: Provider, binary: File) {
        val path = binary.absolutePath
        when {
            provider.usesLumo -> if (LumoPrefs.path != path) LumoPrefs.path = path
            settings.claudePath != path -> settings.update { it.claudePath = path }
        }
    }
}

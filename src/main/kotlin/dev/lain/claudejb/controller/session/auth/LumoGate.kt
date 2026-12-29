package dev.lain.claudejb.controller.session.auth

import dev.lain.claudejb.controller.process.lumo.LumoAuth
import dev.lain.claudejb.model.settings.ClaudeSettings
import dev.lain.claudejb.model.settings.LumoBackend
import dev.lain.claudejb.model.settings.LumoPrefs
import dev.lain.claudejb.model.settings.Provider
import dev.lain.claudejb.model.settings.env.resolveEnv
import java.io.File

object LumoGate {

    fun credential(settings: ClaudeSettings, binary: File): Credential {
        if (LumoPrefs.backend != LumoBackend.LUMO) return Credential.HELD
        val env = settings.resolveEnv()
        if (!env[Provider.LUMO_API_KEY].isNullOrBlank()) return Credential.HELD
        return if (LumoAuth.account(binary, env).signedIn) Credential.HELD else Credential.NONE
    }
}

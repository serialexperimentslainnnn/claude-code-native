package dev.lain.claudejb.controller.session.auth

import dev.lain.claudejb.controller.process.lumo.LumoVault
import dev.lain.claudejb.model.settings.ClaudeSettings
import dev.lain.claudejb.model.settings.LumoBackend
import dev.lain.claudejb.model.settings.LumoLogin
import dev.lain.claudejb.model.settings.LumoPrefs
import dev.lain.claudejb.model.settings.Provider
import dev.lain.claudejb.model.settings.env.resolveEnv

object LumoGate {

    fun credential(settings: ClaudeSettings): Credential {
        if (LumoPrefs.backend != LumoBackend.LUMO) return Credential.HELD
        val env = settings.resolveEnv(Provider.LUMO)
        val home = LumoVault.home(env)
        home?.let(LumoVault::harvest)
        val held = !env[Provider.LUMO_API_KEY].isNullOrBlank() ||
            LumoLogin.apiKey().isNotEmpty() ||
            (home != null && LumoVault.hasSession(home))
        return if (held) Credential.HELD else Credential.NONE
    }
}

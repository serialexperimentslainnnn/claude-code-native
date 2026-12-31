package dev.lain.claudejb.model.settings.env

import dev.lain.claudejb.model.settings.ClaudeSettings
import dev.lain.claudejb.model.settings.LumoBackend
import dev.lain.claudejb.model.settings.LumoLogin
import dev.lain.claudejb.model.settings.LumoPrefs
import dev.lain.claudejb.model.settings.Provider
import dev.lain.claudejb.model.settings.guard.sensitivePolicy

private const val FAKE_FIXTURE_PROP = "claudejb.fakeFixture"

fun ClaudeSettings.parseEnv(): Map<String, String> =
    state.envVars.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") && it.contains("=") }
        .associate { line -> line.substringBefore("=").trim() to line.substringAfter("=").trim() }
        .filterKeys { it.isNotEmpty() }

fun ClaudeSettings.resolveEnv(provider: Provider): Map<String, String> =
    lumoLoginEnv(provider) + auditedScriptEnv() + parseEnv() + fakeFixtureEnv() + providerEnv(provider) + checkpointEnv()

private fun ClaudeSettings.auditedScriptEnv(): Map<String, String> {
    val path = state.sourceScript.trim()
    if (path.isEmpty()) return emptyMap()
    if (!isExecutionTrusted()) {
        SourceScriptAudit.untrusted(path)
        return emptyMap()
    }
    val finding = SourceScriptAudit.findingIn(path, sensitivePolicy(project?.basePath))
    if (finding != null) {
        SourceScriptAudit.refused(path, finding)
        return emptyMap()
    }
    return EnvScriptLoader.load(path)
}

private fun ClaudeSettings.providerEnv(provider: Provider): Map<String, String> =
    Provider.launchEnv(provider, getProviderApiKey(provider)) + lumoBackendEnv(provider)

private fun lumoLoginEnv(provider: Provider): Map<String, String> {
    if (!provider.usesLumo || LumoPrefs.backend != LumoBackend.LUMO) return emptyMap()
    return Provider.launchEnv(provider, LumoLogin.apiKey())
}

private fun ClaudeSettings.lumoBackendEnv(provider: Provider): Map<String, String> {
    if (!provider.usesLumo) return emptyMap()
    val backend = LumoPrefs.backend
    return backend.launchEnv(getLumoBackendKey(backend))
}

private fun ClaudeSettings.checkpointEnv(): Map<String, String> =
    if (state.enableFileCheckpointing) mapOf("CLAUDE_CODE_ENABLE_SDK_FILE_CHECKPOINTING" to "true") else emptyMap()

private fun ClaudeSettings.fakeFixtureEnv(): Map<String, String> {
    if (parseEnv().containsKey("FAKE_FIXTURE")) return emptyMap()
    val fixture = System.getProperty(FAKE_FIXTURE_PROP).orEmpty()
    return if (fixture.isNotBlank()) mapOf("FAKE_FIXTURE" to fixture) else emptyMap()
}

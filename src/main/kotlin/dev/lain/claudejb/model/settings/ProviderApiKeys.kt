package dev.lain.claudejb.model.settings

import com.intellij.credentialStore.CredentialAttributes
import com.intellij.credentialStore.generateServiceName

internal object ProviderApiKeys {

    fun get(provider: Provider): String = read("providerApiKey:${provider.id}")

    fun set(provider: Provider, key: String) = write("providerApiKey:${provider.id}", key)

    fun get(backend: LumoBackend): String = read("lumoBackendKey:${backend.id}")

    fun set(backend: LumoBackend, key: String) = write("lumoBackendKey:${backend.id}", key)

    private fun attributes(slot: String) = CredentialAttributes(generateServiceName("ClaudeCodeNative", slot))

    private fun read(slot: String): String =
        runCatching { SecretStore.readCredential(slot, attributes(slot)) }.getOrNull().orEmpty()

    private fun write(slot: String, key: String) {
        val trimmed = key.trim()
        runCatching { SecretStore.writeCredential(slot, attributes(slot), trimmed.ifEmpty { null }) }
    }
}

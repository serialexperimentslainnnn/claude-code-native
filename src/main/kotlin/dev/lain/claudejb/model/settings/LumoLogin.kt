package dev.lain.claudejb.model.settings

import com.intellij.credentialStore.CredentialAttributes
import com.intellij.credentialStore.generateServiceName
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

internal object LumoLogin {

    class Files(val credentials: String, val account: String)

    private const val SLOT = "lumoLogin"

    private const val EXPIRY_MARGIN_S = 60L

    private val attributes get() = CredentialAttributes(generateServiceName("ClaudeCodeNative", SLOT))

    fun store(files: Files): Boolean {
        val value = buildJsonObject {
            put("credentials", files.credentials)
            put("account", files.account)
        }.toString()
        val kept = runCatching {
            SecretStore.writeCredential(SLOT, attributes, value)
            SecretStore.readCredential(SLOT, attributes) == value
        }.getOrDefault(false)
        if (!kept) SafeAlarm.storeFailed()
        return kept
    }

    fun read(): Files? {
        val stored = runCatching { SecretStore.readCredential(SLOT, attributes) }.getOrNull()?.let(::parse) ?: return null
        return Files(stored.text("credentials") ?: return null, stored.text("account").orEmpty())
    }

    fun clear() {
        runCatching { SecretStore.writeCredential(SLOT, attributes, null) }
    }

    fun apiKey(): String = read()?.let { keyIn(it.credentials) }.orEmpty()

    fun emailFor(key: String?): String {
        if (key.isNullOrBlank()) return ""
        val login = read()?.takeIf { keyIn(it.credentials) == key } ?: return ""
        return parse(login.account)?.text("email").orEmpty()
    }

    fun keyIn(credentials: String): String? {
        val issued = parse(credentials)?.get("api_key") as? JsonObject ?: return null
        val expires = (issued["expires"] as? JsonPrimitive)?.longOrNull
        if (expires != null && expires - System.currentTimeMillis() / 1000 <= EXPIRY_MARGIN_S) return null
        return issued.text("secret")
    }

    private fun parse(text: String): JsonObject? = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull()

    private fun JsonObject.text(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
}

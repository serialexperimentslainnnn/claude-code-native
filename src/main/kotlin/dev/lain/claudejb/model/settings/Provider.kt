package dev.lain.claudejb.model.settings

enum class Provider(val id: String, val label: String, val baseUrl: String?, val beta: Boolean = false) {
    ANTHROPIC("anthropic", "Anthropic", null),
    DEEPSEEK("deepseek", "DeepSeek", "https://api.deepseek.com/anthropic"),
    LUMO("lumo", "Lumo Code", null, beta = true),
    ;

    val menuLabel: String get() = if (beta) "$label (beta)" else label

    val requiresApiKey: Boolean get() = baseUrl != null

    val usesLumo: Boolean get() = this == LUMO

    val acceptsApiKey: Boolean get() = requiresApiKey || usesLumo

    val agentName: String get() = if (usesLumo) "Lumo Code" else "Claude Code"

    companion object {
        val DEFAULT = ANTHROPIC

        const val LUMO_API_KEY = "LUMO_API_KEY"

        fun fromId(id: String?): Provider = entries.firstOrNull { it.id == id } ?: DEFAULT

        fun launchEnv(provider: Provider, apiKey: String?): Map<String, String> {
            val key = apiKey?.trim().orEmpty()
            if (key.isEmpty()) return emptyMap()
            if (provider.usesLumo) return mapOf(LUMO_API_KEY to key)
            val base = provider.baseUrl ?: return emptyMap()
            return mapOf("ANTHROPIC_BASE_URL" to base, "ANTHROPIC_API_KEY" to key)
        }

        fun looksLikeAnthropicKey(key: String): Boolean = key.trim().startsWith("sk-ant-")
    }
}

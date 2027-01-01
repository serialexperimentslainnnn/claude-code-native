package dev.lain.claudejb.model.settings

enum class LumoBackend(val id: String, val label: String, val keyEnv: String?) {
    LUMO("lumo", "Lumo (Proton)", null),
    ANTHROPIC("anthropic", "Anthropic", "ANTHROPIC_API_KEY"),
    OPENAI("openai", "OpenAI", "OPENAI_API_KEY"),
    OPENROUTER("openrouter", "OpenRouter", "OPENROUTER_API_KEY"),
    OLLAMA("ollama", "Ollama (local)", null),
    LMSTUDIO("lmstudio", "LM Studio (local)", null),
    ;

    val needsKey: Boolean get() = keyEnv != null

    val expectsAnthropicKey: Boolean get() = this == ANTHROPIC

    fun launchEnv(apiKey: String?): Map<String, String> = buildMap {
        if (this@LumoBackend != DEFAULT) put(PROVIDER_ENV, id)
        val key = apiKey?.trim().orEmpty()
        if (keyEnv != null && key.isNotEmpty()) put(keyEnv, key)
    }

    companion object {
        val DEFAULT = LUMO

        const val PROVIDER_ENV = "LUMO_PROVIDER"

        fun fromId(id: String?): LumoBackend = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

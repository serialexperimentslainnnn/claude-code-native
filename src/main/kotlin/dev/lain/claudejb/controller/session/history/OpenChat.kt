package dev.lain.claudejb.controller.session.history

import dev.lain.claudejb.model.settings.Provider

data class OpenChat(val id: String, val provider: Provider?) {

    val encoded: String get() = if (provider == null) id else id + SEPARATOR + provider.id

    companion object {
        private const val SEPARATOR = '@'

        fun parse(text: String): OpenChat {
            val at = text.lastIndexOf(SEPARATOR)
            return if (at <= 0) OpenChat(text, null) else OpenChat(text.take(at), Provider.fromId(text.substring(at + 1)))
        }
    }
}

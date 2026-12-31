package dev.lain.claudejb.view.settings.sections

import com.intellij.openapi.options.ConfigurationException
import com.intellij.ui.components.JBPasswordField
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.MAX_LINE_LENGTH_WORD_WRAP
import com.intellij.ui.dsl.builder.Panel
import dev.lain.claudejb.model.settings.ClaudeSettings
import dev.lain.claudejb.model.settings.LumoBackend
import dev.lain.claudejb.model.settings.LumoPrefs
import dev.lain.claudejb.model.settings.Provider
import dev.lain.claudejb.view.settings.SettingsSection
import dev.lain.claudejb.view.settings.labelRenderer
import javax.swing.JComboBox

internal class SettingsLumoSection(private val settings: ClaudeSettings) : SettingsSection {

    private val backendCombo = JComboBox(LumoBackend.entries.toTypedArray()).apply {
        renderer = labelRenderer { (it as? LumoBackend)?.label }
        addActionListener { onBackendSelectionChanged() }
    }
    private val keyField = JBPasswordField()

    override fun addTo(panel: Panel) {
        panel.group("Lumo Code") {
            row("Model backend:") { cell(backendCombo) }
            row("Backend API key:") { cell(keyField).align(AlignX.FILL) }
                .rowComment(NOTE, MAX_LINE_LENGTH_WORD_WRAP)
        }
    }

    override fun reset(s: ClaudeSettings.State) {
        backendCombo.selectedItem = LumoPrefs.backend
        onBackendSelectionChanged()
    }

    override fun validate() {
        val backend = selected()
        if (!backend.needsKey) return
        keyRefusal(backend, String(keyField.password).trim())?.let { throw ConfigurationException(it) }
    }

    private fun keyRefusal(backend: LumoBackend, key: String): String? {
        val anthropicKey = Provider.looksLikeAnthropicKey(key)
        return when {
            key.isEmpty() ->
                "${backend.label} needs its own API key before Lumo Code can use it. Enter the key, or keep the Lumo backend."

            backend.expectsAnthropicKey && !anthropicKey ->
                "An Anthropic key starts with sk-ant-… — paste the key Anthropic issued."

            !backend.expectsAnthropicKey && anthropicKey ->
                "That looks like an Anthropic key (sk-ant-…). ${backend.label} needs a ${backend.label}-issued key."

            else -> null
        }
    }

    override fun apply(s: ClaudeSettings.State) {
        val backend = selected()
        LumoPrefs.backend = backend
        if (backend.needsKey) settings.setLumoBackendKey(backend, String(keyField.password).trim())
    }

    override fun changedFields(s: ClaudeSettings.State): List<Boolean> {
        val backend = selected()
        val keyChanged = backend.needsKey && String(keyField.password).trim() != settings.getLumoBackendKey(backend)
        return listOf(backend != LumoPrefs.backend, keyChanged)
    }

    private fun selected(): LumoBackend = backendCombo.selectedItem as? LumoBackend ?: LumoBackend.DEFAULT

    private fun onBackendSelectionChanged() {
        val b = selected()
        keyField.isEnabled = b.needsKey
        keyField.text = if (b.needsKey) settings.getLumoBackendKey(b) else ""
        keyField.emptyText.text =
            if (b.needsKey) "Required — the key ${b.label} issued, handed to lumo as ${b.keyEnv}" else "${b.label} needs no key"
    }

    private companion object {
        const val NOTE =
            "<b>Lumo (Proton)</b> answers through your Proton sign-in or the Lumo API key above. Any other backend makes " +
                "<code>lumo</code> call that provider directly with a key you bring, passed as <code>LUMO_PROVIDER</code> " +
                "plus the provider's own variable; Ollama and LM Studio run locally and need none. Keys live in the IDE " +
                "password safe and reach only the <code>lumo</code> process. Changing the backend restarts the open Lumo chats."
    }
}

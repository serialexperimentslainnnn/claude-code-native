package dev.lain.claudejb.controller.session

import com.intellij.notification.NotificationAction
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.project.Project
import dev.lain.claudejb.model.protocol.control.ControlProtocol
import dev.lain.claudejb.model.session.history.LegacyModels
import dev.lain.claudejb.model.session.launch.LaunchOptions
import dev.lain.claudejb.model.session.launch.SessionLauncher
import dev.lain.claudejb.model.session.transcript.Speaker
import dev.lain.claudejb.model.settings.ClaudeSettings
import dev.lain.claudejb.model.settings.LaunchDefaults
import dev.lain.claudejb.model.settings.LumoPrefs
import dev.lain.claudejb.model.settings.Provider
import dev.lain.claudejb.util.PluginIdentity

class SessionLiveSettings(
    private val session: ClaudeSession,
    private val project: Project,
    private val edt: (() -> Unit) -> Unit,
    private val fireState: () -> Unit,
    private val write: (String) -> Unit,
) {

    fun changeModel(value: String?, persist: Boolean = true) {
        val resolved = resolve(value)
        val previous = session.launch.model
        session.launch = session.launch.copy(model = resolved)
        if (persist) storeModel(value.orEmpty())
        if (session.isRunning()) {
            session.controlClient.send({ id -> ControlProtocol.setModelRequest(id, resolved) }) { res ->
                if (!res.success) edt { revertModel(previous, resolved, res.error) }
            }
        }
        fireState()
    }

    private fun storeModel(model: String) {
        if (session.provider.usesLumo) LumoPrefs.model = model else ClaudeSettings.getInstance(project).update { it.model = model }
    }

    private fun revertModel(previous: String?, attempted: String?, error: String?) {
        if (session.launch.model != attempted) return
        session.launch = session.launch.copy(model = previous)
        val name = attempted?.let { LegacyModels.labelFor(it) ?: it } ?: "That model"
        val kept = previous?.let { LegacyModels.labelFor(it) ?: it } ?: "the previous model"
        val reason = error?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
        session.transcript.add(Speaker.SYSTEM, "$name is not available on this account$reason — kept $kept.")
        fireState()
    }

    fun changePermissionMode(mode: String) {
        session.launch = session.launch.copy(permissionMode = mode)
        ClaudeSettings.getInstance(project).update { it.permissionMode = mode }
        if (session.isRunning()) {
            val wire = SessionLauncher.binaryPermissionMode(mode)
            write(ControlProtocol.setPermissionModeRequest(ControlProtocol.newRequestId(), wire))
        }
        fireState()
    }

    fun changeEffort(value: String?, persist: Boolean = true) {
        session.launch = session.launch.copy(effort = value)
        if (persist) ClaudeSettings.getInstance(project).update { it.effort = value.orEmpty() }
        fireState()
    }

    fun changeProvider(target: Provider) {
        val settings = ClaudeSettings.getInstance(project)
        val current = session.provider
        if (target == current) return
        if (target.requiresApiKey && settings.getProviderApiKey(target).isBlank()) {
            notifyConfigureProviderKey(target)
            return
        }
        settings.update { it.provider = target.id }
        session.lifecycle.cachedEnv = null
        val next = session.launch.on(target)
        if (current.usesLumo != target.usesLumo) return switchAgent(next.copy(model = LaunchOptions.from(settings, target).model))
        session.launch = next
        fireState()
        if (session.isRunning()) {
            session.systemNotice(restarting(target))
            session.restart(resume = true)
        }
    }

    private fun switchAgent(next: LaunchOptions) {
        val live = session.isRunning() || session.lifecycle.isStarting()
        if (live) session.stop()
        session.forgetAgent()
        session.launch = next.copy(sessionId = null, fork = false)
        fireState()
        if (!live) return
        session.systemNotice(restarting(Provider.fromId(next.provider)))
        session.start(resume = false)
    }

    private fun restarting(target: Provider) = "Provider → ${target.label} — restarting session."

    private fun notifyConfigureProviderKey(target: Provider) {
        NotificationGroupManager.getInstance()
            .getNotificationGroup(PluginIdentity.NOTIFICATION_GROUP)
            .createNotification(
                "Claude Code",
                "${target.label} needs its own API key. Configure it in Settings — the provider isn't switched " +
                    "until a key is set, and your Anthropic credentials are never used for another provider.",
                NotificationType.WARNING,
            )
            .addAction(
                NotificationAction.createSimple("Configure…") {
                    ShowSettingsUtil.getInstance().showSettingsDialog(project, PluginIdentity.SETTINGS_ID)
                },
            )
            .notify(project)
    }

    fun changeThinkingTokens(tokens: Int?, persist: Boolean = true) {
        if (persist) ClaudeSettings.getInstance(project).update { it.thinkingTokens = tokens ?: 0 }
        if (tokens == session.launch.thinkingTokens) return
        val wasRunning = session.isRunning()
        session.launch = session.launch.copy(thinkingTokens = tokens)
        fireState()
        if (wasRunning) {
            val state = if (tokens != null) "on" else "off"
            session.systemNotice("Extended thinking $state — restarting session.")
            session.restart(resume = true)
        }
    }

    fun adoptStored() = adopt(LaunchOptions.from(ClaudeSettings.getInstance(project), session.provider))

    private fun adopt(next: LaunchOptions) {
        val before = session.launch
        val relaunch = before.relaunchDiffers(next)
        val thinkingChanged = before.thinkingTokens != next.thinkingTokens
        val model = next.model ?: before.model.takeIf { session.provider.usesLumo }
        if (resolve(before.model) != resolve(model)) changeModel(model, persist = false)
        if (before.effort != next.effort) changeEffort(next.effort, persist = false)
        if (before.permissionMode != next.permissionMode) changePermissionMode(next.permissionMode)
        changeThinkingTokens(next.thinkingTokens, persist = false)
        val live = session.launch
        session.launch = next.copy(
            model = live.model,
            effort = live.effort,
            permissionMode = live.permissionMode,
            thinkingTokens = live.thinkingTokens,
            sessionId = live.sessionId,
            fork = live.fork,
        )
        fireState()
        if (relaunch && !thinkingChanged && session.isRunning()) {
            session.systemNotice("Launch settings changed — restarting session.")
            session.restart(resume = true)
        }
    }

    private fun resolve(value: String?): String? =
        if (value == LaunchDefaults.RECOMMENDED_ALIAS) session.catalog.preferredDefaultModel() else value
}

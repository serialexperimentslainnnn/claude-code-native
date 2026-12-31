package dev.lain.claudejb.frontend.window

import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.project.DumbAware

internal class ReloadChatAction(private val tabs: ChatTabsPanel) :
    AnAction(
        "Reload Chat View",
        "Reload the chat page and reset its zoom; the conversation and the session are kept",
        AllIcons.Actions.Refresh,
    ),
    DumbAware {

    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.EDT

    override fun update(e: AnActionEvent) {
        e.presentation.isEnabled = tabs.selected != null
    }

    override fun actionPerformed(e: AnActionEvent) = tabs.reloadSelected()
}

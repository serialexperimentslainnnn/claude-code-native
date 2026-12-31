package dev.lain.claudejb.controller.session

import com.intellij.openapi.project.Project
import com.intellij.util.concurrency.AppExecutorUtil
import dev.lain.claudejb.controller.session.guard.GuardRestore
import dev.lain.claudejb.controller.session.history.SessionHistory
import dev.lain.claudejb.model.protocol.control.ControlProtocol
import dev.lain.claudejb.model.protocol.models.SessionRecalledInfo
import dev.lain.claudejb.model.session.history.RecalledRows
import dev.lain.claudejb.model.session.history.SessionTitling
import dev.lain.claudejb.model.session.history.SessionTranscriptReader
import dev.lain.claudejb.model.session.launch.CarriedConversation
import dev.lain.claudejb.model.session.transcript.EntryDTO
import dev.lain.claudejb.model.session.transcript.Speaker
import dev.lain.claudejb.model.session.transcript.ToolState
import dev.lain.claudejb.model.settings.Provider

class SessionPersistence(
    private val s: ClaudeSession,
    private val project: Project,
    private val edt: (() -> Unit) -> Unit,
    private val fireState: () -> Unit,
    private val fireTitleChanged: () -> Unit,
) {

    private val titling = SessionTitling(
        currentTitle = { s.title },
        setTitle = { s.title = it },
        fireTitleChanged = { edt(fireTitleChanged) },
        requestGeneratedTitle = s.queries::requestGeneratedTitle,
    )

    @Volatile private var digest = ""

    val carried: String get() = if (s.launch.fork) digest else ""

    fun restore(savedSessionId: String, dtos: List<EntryDTO>, fork: Boolean = false, provider: Provider = s.provider) {
        s.sessionId = savedSessionId
        s.launch = s.launch.on(provider).copy(fork = fork)
        digest = if (fork && provider.usesLumo) CarriedConversation.digest(dtos) else ""
        s.agentScanner.restoreAdmitted(onTasksReplayed = fireState)
        s.prompts.forgetTurn()
        val saved = s.guard.restore(savedSessionId)
        val withGuard = GuardRestore.reinstate(dtos, GuardRestore.raisedInThisChat(dtos, saved))
        edt {
            s.transcript.clear()
            withGuard.forEach(::replay)
        }
    }

    fun shown(): List<EntryDTO> = s.transcript.entries.filter { it.speaker in CONVERSATION }.map {
        EntryDTO(
            it.speaker.name,
            it.text,
            meta = it.meta,
            toolUseId = it.toolUseId,
            parentToolUseId = it.parentToolUseId,
            filePath = it.filePath,
            commandText = it.commandText,
            messageText = it.messageText,
            failed = it.toolState == ToolState.ERROR,
        )
    }

    fun recall(info: SessionRecalledInfo) = edt {
        if (s.transcript.entries.none { it.speaker == Speaker.USER }) {
            RecalledRows.of(info.lines, SessionTranscriptReader.DEFAULT_RESTORE_CAP).forEach(::replay)
        }
        if (info.title.isNotBlank()) titling.named(info.title) else titleFromFirstPrompt()
    }

    private fun titleFromFirstPrompt() {
        if (s.gitIntegration) return
        s.transcript.entries.firstOrNull { it.speaker == Speaker.USER }?.text?.let(titling::fromPrompt)
    }

    private fun replay(dto: EntryDTO) {
        val speaker = runCatching { Speaker.valueOf(dto.speaker) }.getOrNull() ?: return
        s.transcript.add(
            speaker,
            dto.text,
            meta = dto.meta,
            toolUseId = dto.toolUseId,
            parentToolUseId = dto.parentToolUseId,
            filePath = dto.filePath,
            commandText = dto.commandText,
            messageText = dto.messageText,
            blockedRule = dto.blockedRule,
            bypassedRule = dto.bypassedRule,
            bypassAction = dto.bypassAction,
            toolState = when {
                dto.failed || dto.inFlight -> ToolState.ERROR
                dto.meta == "Task" || dto.meta == "Agent" -> ToolState.ERROR
                else -> ToolState.FINISHED
            },
        )
    }

    fun recordOpenAndTitle(id: String) {
        val lumo = s.provider.usesLumo
        if (lumo) titleFromFirstPrompt()
        AppExecutorUtil.getAppExecutorService().execute {
            if (!lumo && !s.gitIntegration) titling.resolve(id)
            SessionHistory.getInstance(project).setOpenSessions(ChatSessionManager.getInstance(project).openChats())
        }
    }

    fun rename(title: String) {
        val trimmed = title.trim()
        if (trimmed.isBlank()) return
        if (s.isRunning()) s.write(ControlProtocol.renameSessionRequest(ControlProtocol.newRequestId(), trimmed))
        titling.markRenamed()
        s.title = trimmed
        edt(fireTitleChanged)
    }

    private companion object {
        val CONVERSATION = setOf(Speaker.USER, Speaker.ASSISTANT, Speaker.THINKING, Speaker.TOOL, Speaker.TOOL_OUTPUT)
    }
}

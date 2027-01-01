package dev.lain.claudejb.controller.process.lumo

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.KillableProcessHandler
import com.intellij.execution.process.ProcessEvent
import com.intellij.execution.process.ProcessListener
import com.intellij.execution.process.ProcessOutputTypes
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.util.Key
import com.intellij.util.concurrency.AppExecutorUtil
import dev.lain.claudejb.controller.process.AgentProcess
import dev.lain.claudejb.controller.process.LineBuffer
import dev.lain.claudejb.controller.process.StdinChannel
import dev.lain.claudejb.model.protocol.ClaudeEvent
import dev.lain.claudejb.model.protocol.acp.AcpBridge
import dev.lain.claudejb.model.protocol.parse.ProtocolParser
import dev.lain.claudejb.util.LogRedaction
import dev.lain.claudejb.util.thisLogger
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.concurrent.RejectedExecutionException

class LumoProcess(
    private val binary: File,
    private val workDir: File,
    private val args: List<String>,
    private val bridge: AcpBridge,
    private val extraEnv: Map<String, String>,
    private val onEvent: (ClaudeEvent) -> Unit,
    private val onTerminated: (exitCode: Int) -> Unit,
) : AgentProcess {

    private val log = thisLogger()

    private val events = AppExecutorUtil.createBoundedApplicationPoolExecutor("Lumo events", 1)

    private val stdout = LineBuffer(MAX_LINE_LENGTH) { log.warn("Dropping an oversized lumo stdout line ($it bytes)") }

    @Volatile
    private var handler: KillableProcessHandler? = null

    @Volatile
    private var stdin: StdinChannel? = null

    override fun start() {
        LogRedaction.remember(extraEnv)
        val commandLine = GeneralCommandLine(binary.absolutePath).withParameters(args)
            .withWorkDirectory(workDir)
            .withCharset(StandardCharsets.UTF_8)
            .withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE)
            .withEnvironment(extraEnv)
        val processHandler = KillableProcessHandler(commandLine)
        processHandler.setShouldDestroyProcessRecursively(true)
        processHandler.addProcessListener(object : ProcessListener {
            override fun onTextAvailable(event: ProcessEvent, outputType: Key<*>) {
                when (outputType) {
                    ProcessOutputTypes.STDOUT -> stdout.feed(event.text)
                        .forEach { line -> exchange { bridge.fromAgent(line) } }

                    ProcessOutputTypes.STDERR -> if (event.text.isNotBlank()) log.debug { "lumo stderr: ${event.text.trimEnd()}" }

                    else -> Unit
                }
            }

            override fun processTerminated(event: ProcessEvent) {
                log.info("lumo terminated, exitCode=${event.exitCode}")
                deliver { onTerminated(event.exitCode) }
            }
        })
        stdin = StdinChannel(processHandler.processInput)
        handler = processHandler
        processHandler.startNotify()
        log.info("lumo started: ${binary.name} (${args.size} args)")
        exchange { bridge.open() }
    }

    override fun writeLine(line: String): Boolean {
        if (handler == null || stdin?.isOpen != true) {
            log.warn("Dropping a ${line.length}-char line to a stopped lumo")
            return false
        }
        exchange { bridge.fromHost(line) }
        return true
    }

    private fun exchange(step: () -> AcpBridge.Out) {
        synchronized(bridge) {
            val out =
                runCatching(step).onFailure { log.warn("The ACP bridge failed on a line", it) }.getOrNull() ?: return
            out.agent.forEach { stdin?.offer(it) }
            if (out.host.isNotEmpty()) deliver { out.host.forEach(::emit) }
        }
    }

    private fun deliver(task: () -> Unit) {
        try {
            events.execute(task)
        } catch (e: RejectedExecutionException) {
            log.warn("Lumo events dropped after shutdown", e)
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private fun emit(line: String) {
        try {
            ProtocolParser.parse(line).forEach(onEvent)
        } catch (e: Exception) {
            log.warn("Failed to handle a ${line.length}-char lumo event", e)
        }
    }

    override fun isRunning(): Boolean = handler?.let { !it.isProcessTerminated } ?: false

    override fun terminate() {
        val dying = handler ?: return
        handler = null
        stdin?.seal()
        val submitted = runCatching { ApplicationManager.getApplication().executeOnPooledThread { endProcess(dying) } }
        if (submitted.isFailure) endProcess(dying)
    }

    private fun endProcess(dying: KillableProcessHandler) {
        dying.destroyProcess()
        runCatching { dying.processInput.close() }
    }

    private companion object {
        const val MAX_LINE_LENGTH = 16 * 1024 * 1024
    }
}

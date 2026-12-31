package dev.lain.claudejb.controller.process

interface AgentProcess {
    fun start()

    fun writeLine(line: String): Boolean

    fun isRunning(): Boolean

    fun terminate()
}

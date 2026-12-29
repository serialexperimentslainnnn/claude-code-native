package dev.lain.claudejb.controller.process

import com.intellij.util.concurrency.AppExecutorUtil
import dev.lain.claudejb.util.thisLogger
import java.io.IOException
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class StdinChannel(
    private val stream: OutputStream,
    private val executor: Executor = AppExecutorUtil.createBoundedApplicationPoolExecutor(WRITER, 1),
    private val maxPendingBytes: Long = MAX_PENDING_BYTES,
) {
    private val log = thisLogger()
    private val pending = AtomicLong()
    private val broken = AtomicBoolean()

    @Volatile private var sealed = false

    val isOpen: Boolean get() = !sealed && !broken.get()

    fun offer(line: String): Boolean {
        if (!isOpen) return false
        val bytes = "$line\n".toByteArray(StandardCharsets.UTF_8)
        val size = bytes.size.toLong()
        if (pending.addAndGet(size) > maxPendingBytes) {
            pending.addAndGet(-size)
            log.warn("claude stdin is not draining; refused a $size-byte line with ${pending.get()} bytes pending")
            return false
        }
        return try {
            executor.execute { deliver(bytes) }
            true
        } catch (e: RejectedExecutionException) {
            pending.addAndGet(-size)
            log.warn("claude stdin writer is shut down; dropped a $size-byte line", e)
            false
        }
    }

    fun seal() {
        sealed = true
    }

    private fun deliver(bytes: ByteArray) {
        try {
            if (!broken.get()) {
                stream.write(bytes)
                stream.flush()
            }
        } catch (e: IOException) {
            if (broken.compareAndSet(false, true)) {
                log.warn("Could not write to claude stdin; the process is gone or its pipe is closed", e)
            }
        } finally {
            pending.addAndGet(-bytes.size.toLong())
        }
    }

    private companion object {
        const val WRITER = "Claude stdin"

        const val MAX_PENDING_BYTES = 64L * 1024 * 1024
    }
}

package dev.lain.claudejb.controller.process

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class StdinChannelTest {

    @Test
    fun `a pipe that stops draining never blocks the caller`() {
        val release = CountDownLatch(1)
        val executor = Executors.newSingleThreadExecutor()
        val channel = StdinChannel(StalledStream(release), executor)

        assertTimeoutPreemptively(Duration.ofSeconds(2)) {
            repeat(LINES) { assertTrue(channel.offer(CONTROL_RESPONSE)) }
        }

        release.countDown()
        drain(executor)
    }

    @Test
    fun `lines reach the pipe whole, in order and in UTF-8`() {
        val sink = ByteArrayOutputStream()
        val executor = Executors.newSingleThreadExecutor()
        val channel = StdinChannel(sink, executor)

        listOf("first", "è second", "third ✶").forEach { channel.offer(it) }
        drain(executor)

        assertEquals("first\nè second\nthird ✶\n", sink.toString(Charsets.UTF_8))
    }

    @Test
    fun `a broken pipe refuses every line after it`() {
        val executor = Executors.newSingleThreadExecutor()
        val channel = StdinChannel(BrokenStream(), executor)

        assertTrue(channel.offer("lost"))
        awaitIdle(executor)

        assertFalse(channel.isOpen)
        assertFalse(channel.offer("refused"))
        drain(executor)
    }

    @Test
    fun `a line past the pending cap is refused while the pipe is stuck`() {
        val release = CountDownLatch(1)
        val executor = Executors.newSingleThreadExecutor()
        val channel = StdinChannel(StalledStream(release), executor, maxPendingBytes = 16)

        assertTrue(channel.offer("0123456789"))
        assertFalse(channel.offer("0123456789"))

        release.countDown()
        awaitIdle(executor)
        assertTrue(channel.offer("0123456789"))
        drain(executor)
    }

    @Test
    fun `a sealed channel refuses without touching the pipe`() {
        val sink = ByteArrayOutputStream()
        val executor = Executors.newSingleThreadExecutor()
        val channel = StdinChannel(sink, executor)

        channel.seal()

        assertFalse(channel.offer("late"))
        drain(executor)
        assertEquals(0, sink.size())
    }

    @Test
    fun `a shut down writer refuses instead of throwing`() {
        val executor = Executors.newSingleThreadExecutor().apply { shutdown() }
        val channel = StdinChannel(ByteArrayOutputStream(), executor)

        assertFalse(channel.offer("nowhere"))
    }

    private fun awaitIdle(executor: ExecutorService) {
        val idle = CountDownLatch(1)
        executor.execute { idle.countDown() }
        assertTrue(idle.await(5, TimeUnit.SECONDS)) { "the writer never reached the end of its queue" }
    }

    private fun drain(executor: ExecutorService) {
        executor.shutdown()
        assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS)) { "the writer never drained its queue" }
    }

    private class StalledStream(private val release: CountDownLatch) : OutputStream() {
        override fun write(b: Int) {
            release.await()
        }
    }

    private class BrokenStream : OutputStream() {
        override fun write(b: Int) = throw IOException("pipe closed")
    }

    private companion object {
        const val LINES = 64

        const val CONTROL_RESPONSE = "{\"type\":\"control_response\"}"
    }
}

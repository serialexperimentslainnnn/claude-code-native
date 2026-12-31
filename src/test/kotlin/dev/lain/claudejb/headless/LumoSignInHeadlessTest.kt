package dev.lain.claudejb.headless

import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.lain.claudejb.controller.commands.LumoSignIn
import dev.lain.claudejb.controller.process.lumo.LumoAuth
import dev.lain.claudejb.controller.process.lumo.LumoVault
import dev.lain.claudejb.model.settings.LumoLogin
import dev.lain.claudejb.model.settings.SecretStore
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class LumoSignInHeadlessTest : BasePlatformTestCase() {

    private val steps = ArrayList<Pair<String, String?>>()

    private val revoked = AtomicInteger()

    private var done = false

    @Volatile private var command: List<String> = emptyList()

    @Volatile private var env: Map<String, String> = emptyMap()

    private val home get() = File(env.getValue(LumoVault.HOME_ENV))

    override fun setUp() {
        super.setUp()
        SecretStore.storeOverride = mutableMapOf()
    }

    override fun tearDown() {
        try {
            SecretStore.storeOverride = null
        } finally {
            super.tearDown()
        }
    }

    private fun signIn(process: FakeLogin, onSpawn: (File) -> Unit = {}) = LumoSignIn(
        environment = { mapOf("PATH" to "/bin", "LUMO_API_KEY" to "old", "LUMO_PROVIDER" to "openai") },
        state = { step, url, message -> steps += step to (url ?: message) },
        signedIn = { done = true },
        spawn = { line, vars, _ ->
            command = line
            env = vars
            onSpawn(home)
            process
        },
        auth = LumoAuth { _, _ -> revoked.incrementAndGet() > 0 },
    )

    private fun await(what: String, condition: () -> Boolean) =
        PlatformTestUtil.waitWithEventsDispatching(what, condition, 10)

    fun `test the sign-in runs in a private home, vaults the session and leaves nothing behind`() {
        signIn(FakeLogin("$LINK\nWaiting for you\n")) { File(it, "credentials.json").writeText(ISSUED) }.start(File("/x/lumo"))
        await("the sign-in did not finish") { done }

        assertEquals(listOf(File("/x/lumo").absolutePath, "login", "--no-browser"), command)
        assertEquals(setOf("PATH", LumoVault.HOME_ENV, "LUMO_CREDENTIALS"), env.keys)
        assertEquals(listOf("waiting" to null, "url" to LINK, "saving" to null), steps)
        assertEquals("machine-key", LumoLogin.apiKey())
        assertFalse(home.exists())
        assertEquals(0, revoked.get())
    }

    fun `test a session without a key is revoked, removed and explained`() {
        signIn(FakeLogin("$LINK\n")) { File(it, "credentials.json").writeText("""{"tokens":{}}""") }.start(File("/x/lumo"))
        await("no error arrived") { steps.lastOrNull()?.first == "error" }

        assertTrue(steps.last().second!!.contains("API key"))
        assertEquals(1, revoked.get())
        assertFalse(home.exists())
        assertFalse(done)
    }

    fun `test a safe that refuses the session keeps it nowhere`() {
        SecretStore.storeOverride = object : HashMap<String, String>() {
            override fun put(key: String, value: String): String? = null
        }
        signIn(FakeLogin("$LINK\n")) { File(it, "credentials.json").writeText(ISSUED) }.start(File("/x/lumo"))
        await("no error arrived") { steps.lastOrNull()?.first == "error" }

        assertTrue(steps.last().second!!.contains("password safe"))
        assertEquals(1, revoked.get())
        assertFalse(home.exists())
    }

    fun `test cancelling kills lumo and removes its home`() {
        val process = FakeLogin("$LINK\n", endless = true)
        val flow = signIn(process)
        flow.start(File("/x/lumo"))
        await("no link arrived") { steps.lastOrNull()?.first == "url" }
        flow.cancel()
        await("the private home survived the cancel") { !home.exists() }

        assertFalse(process.isAlive)
        assertFalse(done)
        assertEquals("url", steps.last().first)
    }

    fun `test only a complete link is offered`() {
        assertNull(LumoSignIn.loginUrl("Open:\nhttps://account.proton.me/desktop/lo"))
        assertEquals(LINK, LumoSignIn.loginUrl("Open:\n$LINK\r\nWaiting"))
    }

    private class FakeLogin(output: String, endless: Boolean = false) : Process() {

        private val ended = CountDownLatch(if (endless) 1 else 0)

        private val bytes = output.byteInputStream()

        private val stdout = object : InputStream() {
            override fun read(): Int = bytes.read().also { if (it < 0) ended.await() }

            override fun read(target: ByteArray, off: Int, len: Int): Int =
                bytes.read(target, off, len).also { if (it < 0) ended.await() }
        }

        override fun getInputStream(): InputStream = stdout

        override fun getErrorStream(): InputStream = InputStream.nullInputStream()

        override fun getOutputStream(): OutputStream = OutputStream.nullOutputStream()

        override fun waitFor(): Int {
            ended.await()
            return 0
        }

        override fun waitFor(timeout: Long, unit: TimeUnit): Boolean = ended.await(timeout, unit)

        override fun exitValue(): Int = if (isAlive) throw IllegalThreadStateException() else 0

        override fun isAlive(): Boolean = ended.count > 0

        override fun destroy() = ended.countDown()
    }

    private companion object {
        const val LINK = "https://account.proton.me/desktop/login?app=lumo&pv=3#payload=abc"
        const val ISSUED = """{"tokens":{},"api_key":{"id":"i","secret":"machine-key","expires":99999999999}}"""
    }
}

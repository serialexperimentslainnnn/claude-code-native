package dev.lain.claudejb.headless

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.lain.claudejb.controller.process.lumo.LumoAuth
import dev.lain.claudejb.controller.process.lumo.LumoVault
import dev.lain.claudejb.controller.process.lumo.LumoVault.Harvest
import dev.lain.claudejb.controller.session.auth.Credential
import dev.lain.claudejb.controller.session.auth.LumoGate
import dev.lain.claudejb.model.settings.ClaudeSettings
import dev.lain.claudejb.model.settings.LumoBackend
import dev.lain.claudejb.model.settings.LumoLogin
import dev.lain.claudejb.model.settings.LumoPrefs
import dev.lain.claudejb.model.settings.Provider
import dev.lain.claudejb.model.settings.SecretStore
import dev.lain.claudejb.model.settings.SettingsStore
import dev.lain.claudejb.model.settings.env.resolveEnv
import java.io.File
import java.nio.file.Files

class LumoVaultHeadlessTest : BasePlatformTestCase() {

    private lateinit var home: File

    private val settings get() = ClaudeSettings.getInstance(project)

    private val credentials get() = File(home, "credentials.json")

    private val account get() = File(home, "account.json")

    override fun setUp() {
        super.setUp()
        home = Files.createTempDirectory("claudejb-lumo-test").toFile()
        LumoVault.homeOverride = home
        SecretStore.storeOverride = mutableMapOf()
        SettingsStore.load(settings.scope)
        settings.replaceState(ClaudeSettings.State())
        settings.update { it.provider = Provider.LUMO.id }
    }

    override fun tearDown() {
        try {
            settings.replaceState(ClaudeSettings.State())
            LumoPrefs.backend = LumoBackend.LUMO
            LumoVault.homeOverride = null
            SecretStore.storeOverride = null
            home.deleteRecursively()
        } finally {
            super.tearDown()
        }
    }

    private fun blob(key: String = "machine-key", inSeconds: Long = 3_600) =
        """{"tokens":{"uid":"u"},"master_key":"m","api_key":{"id":"i","secret":"$key","expires":${
            System.currentTimeMillis() / 1000 + inSeconds
        }}}"""

    private fun signInFromTheTerminal(blob: String = blob()) {
        credentials.writeText(blob)
        account.writeText("""{"email":"me@proton.me","store":"file"}""")
    }

    fun `test a terminal sign-in moves into the safe and leaves the disk`() {
        signInFromTheTerminal()

        assertEquals(Harvest.TAKEN, LumoVault.harvest(home))
        assertFalse(credentials.exists())
        assertFalse(account.exists())
        assertEquals("machine-key", LumoLogin.apiKey())
        assertEquals("me@proton.me", LumoLogin.emailFor("machine-key"))
        assertEquals("another key is not this account", "", LumoLogin.emailFor("typed-key"))
    }

    fun `test a safe that does not keep the value leaves the file where it is`() {
        signInFromTheTerminal()
        SecretStore.storeOverride = object : HashMap<String, String>() {
            override fun put(key: String, value: String): String? = null
        }

        assertEquals(Harvest.REFUSED, LumoVault.harvest(home))
        assertTrue(credentials.exists())
        assertTrue(account.exists())
    }

    fun `test a session without a usable key is not taken, and lumo keeps using it`() {
        signInFromTheTerminal("""{"tokens":{"uid":"u"},"master_key":"m"}""")

        assertEquals(Harvest.NO_KEY, LumoVault.harvest(home))
        assertTrue(credentials.exists())
        assertEquals(Credential.HELD, LumoGate.credential(settings))
    }

    fun `test only a private home is ever emptied`() {
        signInFromTheTerminal()
        LumoVault.discard(home)
        assertTrue(credentials.exists())

        val temporary = LumoVault.privateHome()
        File(temporary, "config.toml").writeText("x")
        LumoVault.discard(temporary)
        assertFalse(temporary.exists())
    }

    fun `test an expired key is not handed out`() {
        assertTrue(LumoLogin.store(LumoLogin.Files(blob(inSeconds = 30), "")))

        assertEquals("", LumoLogin.apiKey())
        assertEquals(Credential.NONE, LumoGate.credential(settings))
    }

    fun `test the gate harvests, and with nothing anywhere it asks for the sign-in`() {
        assertEquals(Credential.NONE, LumoGate.credential(settings))

        signInFromTheTerminal()
        assertEquals(Credential.HELD, LumoGate.credential(settings))
        assertFalse(credentials.exists())
        assertEquals(Credential.HELD, LumoGate.credential(settings))
    }

    fun `test the vaulted key reaches lumo and a typed key outranks it`() {
        LumoLogin.store(LumoLogin.Files(blob(), ""))
        assertEquals("machine-key", settings.resolveEnv()[Provider.LUMO_API_KEY])

        settings.setProviderApiKey(Provider.LUMO, "typed-key")
        assertEquals("typed-key", settings.resolveEnv()[Provider.LUMO_API_KEY])
    }

    fun `test the vaulted key stays out of every other provider and backend`() {
        LumoLogin.store(LumoLogin.Files(blob(), ""))
        LumoPrefs.backend = LumoBackend.OLLAMA
        assertNull(settings.resolveEnv()[Provider.LUMO_API_KEY])

        LumoPrefs.backend = LumoBackend.LUMO
        settings.update { it.provider = Provider.ANTHROPIC.id }
        assertNull(settings.resolveEnv()[Provider.LUMO_API_KEY])
    }

    fun `test signing out revokes from a private home that does not outlive it`() {
        signInFromTheTerminal()
        var used: File? = null
        val auth = LumoAuth { _, env ->
            assertNull(env[Provider.LUMO_API_KEY])
            assertEquals("file", env["LUMO_CREDENTIALS"])
            used = File(env.getValue(LumoVault.HOME_ENV)).also { assertTrue(File(it, "credentials.json").isFile) }
            true
        }

        assertTrue(auth.signOut(File("lumo"), mapOf(Provider.LUMO_API_KEY to "k")))
        val place = checkNotNull(used)
        assertFalse(home.canonicalPath == place.canonicalPath)
        assertFalse(place.exists())
        assertFalse(credentials.exists())
        assertNull(LumoLogin.read())
        assertEquals(Credential.NONE, LumoGate.credential(settings))
    }

    fun `test an unconfirmed revocation is reported and still signs out here`() {
        LumoLogin.store(LumoLogin.Files(blob(), ""))
        assertFalse(LumoAuth { _, _ -> false }.signOut(File("lumo"), emptyMap()))
        assertNull(LumoLogin.read())

        LumoLogin.store(LumoLogin.Files(blob(), ""))
        assertFalse(LumoAuth { _, _ -> true }.signOut(null, emptyMap()))
        assertNull(LumoLogin.read())
    }

    fun `test logout output decides whether Proton confirmed`() {
        assertTrue(LumoAuth.confirmed(0, "Signed out."))
        assertFalse(LumoAuth.confirmed(1, "Signed out."))
        assertFalse(LumoAuth.confirmed(0, "Couldn't revoke the API key"))
        assertFalse(LumoAuth.confirmed(0, "Not signed in."))
    }
}

package dev.lain.claudejb.headless

import com.intellij.openapi.util.Disposer
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import dev.lain.claudejb.controller.session.ClaudeSession
import dev.lain.claudejb.model.protocol.models.ContextUsage
import dev.lain.claudejb.model.protocol.models.RateLimitInfo
import dev.lain.claudejb.model.session.launch.LaunchOptions
import dev.lain.claudejb.model.settings.ClaudeSettings
import dev.lain.claudejb.model.settings.LumoPrefs
import dev.lain.claudejb.model.settings.Provider
import dev.lain.claudejb.model.settings.SecretStore

class SessionLiveSettingsHeadlessTest : BasePlatformTestCase() {

    private lateinit var session: ClaudeSession

    private val settings get() = ClaudeSettings.getInstance(project)

    override fun setUp() {
        super.setUp()
        SecretStore.storeOverride = mutableMapOf()
        session = ClaudeSession(project, "Chat")
        Disposer.register(testRootDisposable, session)
    }

    override fun tearDown() {
        try {
            settings.replaceState(ClaudeSettings.State())
            LumoPrefs.model = ""
            SecretStore.storeOverride = null
        } finally {
            super.tearDown()
        }
    }

    fun `test a model chosen from the composer is the one the next chat starts with`() {
        session.settings.changeModel("sonnet")
        assertEquals("sonnet", session.launch.model)
        assertEquals("sonnet", settings.state.model)
        assertEquals("sonnet", LaunchOptions.from(settings).model)
    }

    fun `test effort and thinking chosen from the composer are stored like the mode pill already was`() {
        session.settings.changeEffort("low")
        session.settings.changeThinkingTokens(null)
        assertEquals("low", settings.state.effort)
        assertEquals(0, settings.state.thinkingTokens)

        session.settings.changeThinkingTokens(1)
        assertEquals(1, settings.state.thinkingTokens)
    }

    private fun onClaudeWithAHistory() {
        settings.update {
            it.provider = Provider.ANTHROPIC.id
            it.model = ""
        }
        session.settings.adoptStored()
        session.sessionId = "claude-1"
        session.lifecycle.needsLogin = true
        session.signals.lastContextUsage = ContextUsage(totalTokens = 10, maxTokens = 100, percentage = 10.0)
        session.signals.rateLimits = mapOf("five_hour" to RateLimitInfo(utilization = 0.5))
        session.tokens.onLiveUsage(1, 0, 0, 5)
    }

    private fun assertNothingOfClaudeIsLeft() {
        assertEquals(Provider.LUMO.id, session.launch.provider)
        assertNull("a Claude conversation cannot be resumed by lumo", session.sessionId)
        assertFalse(session.lifecycle.needsLogin)
        assertNull(session.signals.lastContextUsage)
        assertTrue(session.signals.rateLimits.isEmpty())
        assertEquals(0, session.tokens.totalTokens())
    }

    fun `test the provider chosen for new chats leaves an open chat on its own`() {
        onClaudeWithAHistory()
        settings.update { it.provider = Provider.LUMO.id }
        session.settings.adoptStored()
        assertEquals(Provider.ANTHROPIC, session.provider)
        assertEquals("claude-1", session.sessionId)
    }

    fun `test choosing Lumo in one chat leaves the other chats on theirs`() {
        val other = ClaudeSession(project, "Other").also { Disposer.register(testRootDisposable, it) }
        onClaudeWithAHistory()
        other.settings.adoptStored()
        session.settings.changeProvider(Provider.LUMO)
        other.settings.adoptStored()
        assertEquals(Provider.LUMO, session.provider)
        assertEquals(Provider.ANTHROPIC, other.provider)
        assertEquals("new chats start on the last provider chosen", Provider.LUMO, settings.provider)
    }

    fun `test adopting the settings keeps a fork a fork`() {
        session.persistence.restore("claude-1", emptyList(), fork = true)
        session.settings.adoptStored()
        assertTrue(session.launch.fork)
    }

    fun `test Lumo chosen in the chat takes over the same way`() {
        onClaudeWithAHistory()
        session.settings.changeProvider(Provider.LUMO)
        assertNothingOfClaudeIsLeft()
    }

    fun `test the first settings a restored chat adopts keep its conversation`() {
        session.persistence.restore("lumo-1", emptyList(), provider = Provider.LUMO)
        session.settings.adoptStored()
        assertEquals("lumo-1", session.sessionId)
        assertEquals(Provider.LUMO, session.provider)
    }

    fun `test each agent keeps its own model, and a Lumo one is never handed to Claude`() {
        LumoPrefs.model = "lumo-max"
        settings.update { it.model = "lumo-lite" }
        assertEquals("lumo-max", LaunchOptions.from(settings, Provider.LUMO).model)
        assertNull(LaunchOptions.from(settings, Provider.ANTHROPIC).model)
        settings.update { it.model = "sonnet" }
        assertEquals("sonnet", LaunchOptions.from(settings, Provider.ANTHROPIC).model)
    }

    fun `test a model chosen in a Lumo chat is kept for Lumo and leaves Claude's alone`() {
        settings.update { it.model = "sonnet" }
        session.settings.changeProvider(Provider.LUMO)
        session.settings.changeModel("lumo-max")
        assertEquals("lumo-max", LumoPrefs.model)
        assertEquals("sonnet", settings.state.model)
    }

    fun `test adopting the stored settings changes the session and leaves the store as it was`() {
        settings.update { it.model = "haiku" }
        session.settings.changeModel("sonnet", persist = false)
        assertEquals("sonnet", session.launch.model)
        assertEquals("haiku", settings.state.model)
    }
}

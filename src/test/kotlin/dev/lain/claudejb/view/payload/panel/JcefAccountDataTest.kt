package dev.lain.claudejb.view.payload.panel

import dev.lain.claudejb.controller.process.auth.AccountProfile
import dev.lain.claudejb.controller.process.auth.AuthCli
import dev.lain.claudejb.model.protocol.models.AccountInfo
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class JcefAccountDataTest {

    private val vaulted = AccountProfile.Identity(email = "vaulted@example.com", org = "Vaulted Org")

    @Test
    fun `the vaulted profile fills email and organization when the earlier sources carry neither`() {
        val card = JcefAccountData.accountJson(
            account = AccountInfo(),
            probe = AuthCli.AuthState(loggedIn = true, authMethod = "oauth_token", apiProvider = "firstParty"),
            stored = null,
            vaultedPlan = null,
            profile = vaulted,
        )
        requireNotNull(card)
        assertEquals("vaulted@example.com", card["email"]!!.jsonPrimitive.content)
        assertEquals("Vaulted Org", card["org"]!!.jsonPrimitive.content)
    }

    @Test
    fun `the probe and the stored reply both win over the vaulted profile`() {
        val card = JcefAccountData.accountJson(
            account = AccountInfo(),
            probe = AuthCli.AuthState(email = "probe@example.com"),
            stored = AuthCli.AuthState(orgName = "Stored Org"),
            vaultedPlan = null,
            profile = vaulted,
        )
        requireNotNull(card)
        assertEquals("probe@example.com", card["email"]!!.jsonPrimitive.content)
        assertEquals("Stored Org", card["org"]!!.jsonPrimitive.content)
    }

    @Test
    fun `with Lumo the card carries what the agent reported and never the Claude plan in the safe`() {
        val card = JcefAccountData.lumoAccountJson(AccountInfo(email = "me@proton.me", apiProvider = "Lumo"))
        requireNotNull(card)
        assertEquals("me@proton.me", card["email"]!!.jsonPrimitive.content)
        assertEquals("Lumo", card["provider"]!!.jsonPrimitive.content)
        assertTrue(card["plan"] is JsonNull)
        assertTrue(card["org"] is JsonNull)
        assertNull(JcefAccountData.lumoAccountJson(AccountInfo()))
    }

    @Test
    fun `a session with no account and no auth status has no card, whatever the safe holds`() {
        assertNull(
            JcefAccountData.accountJson(
                account = AccountInfo(),
                probe = null,
                stored = null,
                vaultedPlan = "max",
                profile = vaulted,
            ),
        )
    }
}

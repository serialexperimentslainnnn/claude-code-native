package dev.lain.claudejb.view.payload.menu

import dev.lain.claudejb.model.settings.ClaudeSettings
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RemoteControlMenuRowTest {

    private fun groups(offered: Boolean): List<String> {
        val selected = SettingsMenuRows.Selected(
            models = emptyList(),
            model = "lumo-max",
            effort = null,
            mode = "default",
            remoteControlOffered = offered,
        )
        return SettingsMenuRows.json("test", ClaudeSettings.State(), selected)
            .map { it.jsonObject.getValue("group").jsonPrimitive.content }
    }

    @Test
    fun `an agent without remote control gets no remote control row`() {
        assertFalse("Remote control" in groups(offered = false))
        assertTrue("Remote control" in groups(offered = true))
    }
}

package dev.lain.claudejb.model.protocol.acp

import dev.lain.claudejb.model.protocol.ClaudeJson
import dev.lain.claudejb.model.protocol.models.AccountInfo
import dev.lain.claudejb.model.protocol.models.InitializeResponse
import dev.lain.claudejb.model.protocol.models.ModelInfo
import dev.lain.claudejb.model.protocol.models.SlashCommand
import dev.lain.claudejb.model.protocol.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

class AcpCatalog {

    var models: List<ModelInfo> = emptyList()
        private set

    var model: String = ""

    var mode: String = ""

    private var commands: List<SlashCommand> = emptyList()

    fun offers(value: String?): Boolean = value != null && models.any { it.value == value }

    fun adoptOptions(options: JsonArray?) {
        options?.filterIsInstance<JsonObject>()?.forEach { option ->
            val choices = (option["options"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
            when (option.str("id")) {
                "model" -> {
                    models = choices.mapNotNull { c ->
                        c.str("value")?.let { ModelInfo(it, c.str("name").orEmpty(), c.str("description").orEmpty()) }
                    }
                    option.str("currentValue")?.let { model = it }
                }

                "mode" -> option.str("currentValue")?.let { mode = it }
            }
        }
    }

    fun adoptCommands(update: JsonObject): JsonArray {
        commands =
            (update["availableCommands"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().mapNotNull { c ->
                val name = c.str("name") ?: return@mapNotNull null
                SlashCommand(name, c.str("description").orEmpty(), (c["input"] as? JsonObject)?.str("hint").orEmpty())
            }
        return ClaudeJson.encodeToJsonElement(
            kotlinx.serialization.builtins.ListSerializer(SlashCommand.serializer()),
            commands,
        )
            as JsonArray
    }

    fun initializeResponse(account: String): JsonObject = ClaudeJson.encodeToJsonElement(
        InitializeResponse.serializer(),
        InitializeResponse(
            commands = commands,
            models = models,
            account = AccountInfo(email = account, apiProvider = "Lumo"),
        ),
    ).jsonObject
}

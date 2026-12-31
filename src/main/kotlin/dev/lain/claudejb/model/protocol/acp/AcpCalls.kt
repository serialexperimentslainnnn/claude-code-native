package dev.lain.claudejb.model.protocol.acp

import kotlinx.serialization.json.JsonObject

class AcpReply(val error: JsonObject?, val result: JsonObject)

class AcpCalls {

    private val waiting = HashMap<Long, (AcpReply, AcpBridge.Out) -> Unit>()
    private var nextId = 0L

    fun ask(out: AcpBridge.Out, method: String, params: JsonObject, onReply: (AcpReply, AcpBridge.Out) -> Unit) {
        val id = ++nextId
        waiting[id] = onReply
        out.agent += AcpWire.request(id, method, params)
    }

    fun settle(id: Long, msg: JsonObject, out: AcpBridge.Out) {
        val onReply = waiting.remove(id) ?: return
        onReply(AcpReply(msg["error"] as? JsonObject, msg["result"] as? JsonObject ?: JsonObject(emptyMap())), out)
    }
}

package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import xyz.robinjoon.flowbook.design.adapter.inbound.web.compact
import xyz.robinjoon.flowbook.design.application.model.CurrentValue

/** 충돌한 대상의 지금 값. 지워졌으면 `gone`이다. 모두 적으면 [MAX_BYTES]를 넘을 때는 대상만 알린다. */
internal object CurrentValueJson {
    private const val MAX_BYTES = 8_000

    fun write(current: List<CurrentValue>): Map<String, Any?> {
        val values = current.map(::write)
        return if (jsonSize(values) <= MAX_BYTES) compact("current" to values) else mapOf("changed" to current.map(::target))
    }

    private fun target(current: CurrentValue): String =
        when (current) {
            is CurrentValue.OfNode -> "node ${current.id}"
            is CurrentValue.OfBody -> "body ${current.node}"
            is CurrentValue.OfKitVersion -> "use_kit"
            is CurrentValue.OfFrame -> "frame"
            is CurrentValue.OfPart -> "part ${current.id}"
            is CurrentValue.OfToken -> "token ${current.name}"
        }

    private fun write(current: CurrentValue): Map<String, Any?> =
        when (current) {
            is CurrentValue.OfNode -> current.node?.let { mapOf("node" to NodeJson.write(it)) } ?: gone("node", current.id.value)
            is CurrentValue.OfBody -> mapOf("at" to current.node.value) + (current.body?.let(FlowOpJson::write) ?: mapOf("gone" to true))
            is CurrentValue.OfKitVersion -> mapOf("use_kit" to current.version)
            is CurrentValue.OfFrame -> mapOf("frame" to current.frame.code)
            is CurrentValue.OfPart -> current.part?.let { mapOf("part" to KitJson.part(it)) } ?: gone("part", current.id.value)
            is CurrentValue.OfToken -> current.token?.let { mapOf("token" to KitJson.token(it)) } ?: gone("token", current.name)
        }

    private fun gone(
        kind: String,
        id: String,
    ) = mapOf(kind to id, "gone" to true)
}

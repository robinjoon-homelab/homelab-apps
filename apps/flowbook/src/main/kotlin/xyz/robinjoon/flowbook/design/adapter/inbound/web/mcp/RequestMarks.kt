package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import tools.jackson.databind.JsonNode
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.text
import xyz.robinjoon.flowbook.design.application.model.RequestMark
import java.security.MessageDigest
import java.util.HexFormat

/** 다시 보낸 요청이 처음과 같은 내용인지 견줄 지문을 만든다. 이름을 적은 순서는 내용이 아니다. */
internal object RequestMarks {
    private const val OP_ID = "opId"
    private const val MAX_LENGTH = 100

    fun of(
        tool: String,
        input: JsonInput,
    ): RequestMark {
        val opId = input.text(OP_ID)
        if (opId.isBlank() || opId.length > MAX_LENGTH) throw InvalidInputException(OP_ID, listOf("1-$MAX_LENGTH characters"))
        val content =
            input.names
                .sorted()
                .filter { it != OP_ID }
                .joinToString { "$it:${input.raw(it)?.let(::canonical)}" }
        return RequestMark(opId, HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest("$tool $content".toByteArray())))
    }

    private fun canonical(json: JsonNode): String =
        when {
            json.isObject -> json.properties().sortedBy { it.key }.joinToString(",", "{", "}") { "${it.key}:${canonical(it.value)}" }
            json.isArray -> json.values().joinToString(",", "[", "]", transform = ::canonical)
            else -> json.toString()
        }
}

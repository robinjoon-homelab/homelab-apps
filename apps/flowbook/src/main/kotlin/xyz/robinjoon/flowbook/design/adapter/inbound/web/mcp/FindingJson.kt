package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import xyz.robinjoon.flowbook.design.application.model.CurrentValue
import xyz.robinjoon.flowbook.design.application.model.LocatedFinding
import xyz.robinjoon.flowbook.design.domain.Finding

/** 거절과 빈틈은 앞의 [LIMIT]개만 주고 전체 수를 함께 알린다. */
internal object FindingJson {
    private const val LIMIT = 20

    fun located(findings: List<LocatedFinding>): Map<String, Any> =
        mapOf(
            "findings" to
                findings.take(LIMIT).map {
                    compact("op" to it.op) + write(it.finding) +
                        compact("try" to it.alternatives.map { part -> part.value })
                },
            "total" to findings.size,
        )

    fun left(findings: List<Finding>): Map<String, Any> = compact("left" to findings.take(LIMIT).map(::write)) + ("total" to findings.size)

    fun write(finding: Finding): Map<String, Any> =
        compact("rule" to finding.rule.name, "at" to finding.target.joinToString("/").ifEmpty { null }, "values" to finding.values)
}

/** 충돌한 대상의 지금 값. 지워졌으면 `gone`이다. */
internal object CurrentValueJson {
    fun write(current: CurrentValue): Map<String, Any?> =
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

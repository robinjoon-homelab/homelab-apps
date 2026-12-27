package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import xyz.robinjoon.flowbook.design.adapter.inbound.web.compact
import xyz.robinjoon.flowbook.design.application.model.LocatedFinding
import xyz.robinjoon.flowbook.design.domain.Finding

/** 거절과 빈틈은 앞의 [LIMIT]개만 주고 전체 수를 함께 알린다. 부품별로 묶은 거절은 [GROUPED_BYTES]까지만 준다. */
internal object FindingJson {
    private const val LIMIT = 20
    private const val GROUPED_BYTES = 900

    fun located(findings: List<LocatedFinding>): Map<String, Any> {
        val written = findings.take(LIMIT).map(::write)
        val kept = if (findings.any { it.count > 1 }) written.within(GROUPED_BYTES) else written
        return mapOf("findings" to kept, "total" to findings.sumOf { it.count })
    }

    private fun write(found: LocatedFinding): Map<String, Any> {
        val part = found.part?.value?.takeIf { it !in found.finding.values }
        val count = found.count.takeIf { it > 1 }
        return compact("op" to found.op) + write(found.finding) +
            compact("part" to part, "count" to count, "try" to found.alternatives.map { it.value })
    }

    private fun List<Map<String, Any>>.within(limit: Int): List<Map<String, Any>> {
        val sizes = runningFold(0) { size, finding -> size + jsonSize(finding) }.drop(1)
        return take(sizes.count { it <= limit }.coerceAtLeast(1))
    }

    fun left(findings: List<Finding>): Map<String, Any> = compact("left" to findings.take(LIMIT).map(::write)) + ("total" to findings.size)

    fun write(finding: Finding): Map<String, Any> =
        compact("rule" to finding.rule.name, "at" to finding.target.joinToString("/").ifEmpty { null }, "values" to finding.values)
}

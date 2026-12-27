package xyz.robinjoon.flowbook.design.domain.flow.screen

import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.PartCatalog

/** 흐름의 모든 본문을 함께 검사한다. */
internal class BodyReview(
    private val drawings: Drawings,
    catalog: PartCatalog,
) {
    private val limits = ExemptionLimits(catalog)
    private val checks = drawings.all.associate { it.node.id to ElementCheck(catalog, it.usable).findings(it.elements) }
    private val repeated = limits.repeated(drawings.all)

    val violations: List<Finding> =
        drawings.findings +
            drawings.all.flatMap { elements(it) + limits.drawing(it) } +
            repeated.flatMap { it.drop(ALLOWED_SCREENS) }

    val warnings: List<Finding> = repeated.filter { it.size == ALLOWED_SCREENS }.map { it.last() }

    // 화면 본문의 잘못은 그 화면의 모든 상태에도 나타난다. 화면에서 한 번만 알린다.
    private fun elements(drawing: Drawing): List<Finding> {
        val own = checks.getValue(drawing.node.id)
        val inherited = if (drawing.node.id == drawing.screen.id) emptySet() else checks[drawing.screen.id].orEmpty().toSet()
        return own.filter { it !in inherited }.map { it.at(drawing.node.id) }
    }

    private companion object {
        const val ALLOWED_SCREENS = 2
    }
}

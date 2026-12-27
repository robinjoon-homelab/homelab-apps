package xyz.robinjoon.flowbook.design.domain.flow.screen

import xyz.robinjoon.flowbook.design.domain.Finding

/** 직접 그린 예외가 디자인 시스템을 대신하지 못하게 한다. 사용자에게 보이는 요소만 센다. */
internal object ExemptionLimits {
    // 배치용 부품은 겹겹이 넣어도 화면에 보이는 것이 늘지 않아 부품 수에서 뺀다.
    fun drawing(drawing: Drawing): List<Finding> {
        val pieces = drawing.seen.sumOf { (it.element as? Exemption)?.pieces?.size ?: 0 }
        val parts = drawing.seen.count { it.element is PartUse && !it.layout }
        val total = parts + pieces
        return listOfNotNull(
            Finding(ScreenRule.EMPTY_BODY).takeIf { drawing.seen.all(SeenElement::layout) },
            Finding(ScreenRule.EXEMPTION_RATIO_EXCEEDED, values = listOf("$pieces", "$total")).takeIf { pieces * 10 > total },
        ).map { it.at(drawing.node.id) }
    }

    /** 같은 모양이 나온 화면마다 처음 나온 곳을 모은다. 상태는 주인 화면과 같은 화면으로 센다. */
    fun repeated(drawings: List<Drawing>): List<List<Finding>> =
        drawings
            .flatMap { drawing -> drawing.seen.mapNotNull { it.element as? Exemption }.map { drawing to it } }
            .flatMap { place -> place.second.shapes.map { it to place } }
            .groupBy({ (shape, _) -> shape }, { (_, place) -> place })
            .values
            .map { places -> places.distinctBy { (drawing, _) -> drawing.screen.id } }
            .map { places ->
                val screens = places.map { (drawing, _) -> drawing.screen.id.value }
                places.map { (drawing, exemption) ->
                    Finding(ScreenRule.EXEMPTION_REPEATED, listOf(drawing.node.id.value, exemption.id.value), screens)
                }
            }
}

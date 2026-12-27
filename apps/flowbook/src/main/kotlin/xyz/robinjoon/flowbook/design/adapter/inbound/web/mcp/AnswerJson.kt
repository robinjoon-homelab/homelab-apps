package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import xyz.robinjoon.flowbook.design.application.model.Answer
import xyz.robinjoon.flowbook.design.application.model.ElementRow
import xyz.robinjoon.flowbook.design.application.model.FlowStatus
import xyz.robinjoon.flowbook.design.domain.flow.FlowTarget

/** `read`의 답 하나를 적는다. */
internal object AnswerJson {
    private const val MAX_PLACES = 50

    /** [ids]를 적으면 디자인 시스템에서 그 부품과 토큰만 자세히 준다. */
    fun write(
        answer: Answer,
        ids: List<String>,
    ): Map<String, Any?> =
        when (answer) {
            is Answer.OfStatus -> status(answer.status)
            is Answer.OfKitStatus -> mapOf("released" to answer.released) + FindingJson.left(answer.left)
            is Answer.OfGraph -> mapOf("nodes" to answer.nodes.map(NodeJson::write))
            is Answer.OfBody -> FlowOpJson.write(answer.body)
            is Answer.OfRows -> mapOf("rows" to answer.rows.map(::row))
            is Answer.OfSearch -> search(answer)
            is Answer.OfKit -> mapOf("kit" to (answer.released ?: "draft")) + KitJson.write(answer.design, ids)
            is Answer.OfChanges -> changes(answer.targets)
            is Answer.Missing -> mapOf("error" to "not_found", "at" to answer.what)
        }

    private fun status(status: FlowStatus) =
        compact("stage" to status.stage.code, "kit" to status.kit, "frame" to status.frame.code) + FindingJson.left(status.left)

    private fun row(row: ElementRow) =
        listOf(row.id.value, row.part, row.text, row.transitions.joinToString(" ")).dropLastWhile { it.isEmpty() }

    private fun search(answer: Answer.OfSearch) =
        mapOf("at" to answer.places.take(MAX_PLACES).map { "${it.node}/${it.element}" }, "total" to answer.places.size)

    private fun changes(targets: Set<FlowTarget>): Map<String, Any> =
        compact(
            "nodes" to targets.filterIsInstance<FlowTarget.OfNode>().map { it.id.value },
            "bodies" to targets.filterIsInstance<FlowTarget.OfBody>().map { it.node.value },
            "kit" to (FlowTarget.OfKit in targets),
            "frame" to (FlowTarget.OfFrame in targets),
        )
}

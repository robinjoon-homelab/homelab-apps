package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import xyz.robinjoon.flowbook.design.adapter.inbound.web.compact
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.flag
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.texts
import xyz.robinjoon.flowbook.design.application.model.Answer
import xyz.robinjoon.flowbook.design.application.model.ElementRow
import xyz.robinjoon.flowbook.design.application.model.FlowStatus
import xyz.robinjoon.flowbook.design.application.model.FlowVersion
import xyz.robinjoon.flowbook.design.domain.flow.FlowTarget
import java.time.temporal.ChronoUnit

/** `read`의 답 하나를 적는다. */
internal object AnswerJson {
    private const val MAX_PLACES = 50

    fun write(
        answer: Answer,
        question: JsonInput,
    ): Map<String, Any?> =
        when (answer) {
            is Answer.OfStatus -> status(answer.status)
            is Answer.OfKitStatus -> mapOf("released" to answer.released) + FindingJson.left(answer.left)
            is Answer.OfGraph -> mapOf("nodes" to answer.nodes.map(NodeJson::write))
            is Answer.OfBody -> FlowOpJson.write(answer.body)
            is Answer.OfRows -> mapOf("rows" to answer.rows.map(::row))
            is Answer.OfSearch -> search(answer)
            is Answer.OfKit -> kit(answer, question)
            is Answer.OfChanges -> changes(answer.targets)
            is Answer.OfVersions -> mapOf("versions" to answer.versions.map(::version))
            is Answer.Missing -> mapOf("error" to "not_found", "at" to answer.what)
        }

    private fun kit(
        answer: Answer.OfKit,
        question: JsonInput,
    ) = mapOf("kit" to (answer.released ?: "draft")) + KitJson.write(answer.design, question.texts("ids"), question.flag("look"))

    private fun status(status: FlowStatus) =
        compact("stage" to status.stage.code, "kit" to status.kit, "frame" to status.frame.code) + FindingJson.left(status.left) +
            compact("open_threads" to status.openThreads.takeIf { it > 0 })

    private fun row(row: ElementRow) =
        listOf(row.id.value, row.part, row.text, row.transitions.joinToString(" ")).dropLastWhile { it.isEmpty() }

    private fun search(answer: Answer.OfSearch) =
        mapOf("at" to answer.places.take(MAX_PLACES).map { "${it.node}/${it.element}" }, "total" to answer.places.size)

    private fun version(version: FlowVersion) =
        compact(
            "version" to version.number,
            "summary" to version.revision.summary,
            "by" to version.revision.author,
            "client" to version.revision.client,
            "at" to
                version.revision.at
                    .truncatedTo(ChronoUnit.SECONDS)
                    .toString(),
        )

    private fun changes(targets: Set<FlowTarget>): Map<String, Any> =
        compact(
            "nodes" to targets.filterIsInstance<FlowTarget.OfNode>().map { it.id.value },
            "bodies" to targets.filterIsInstance<FlowTarget.OfBody>().map { it.node.value },
            "kit" to (FlowTarget.OfKit in targets),
            "frame" to (FlowTarget.OfFrame in targets),
        )
}

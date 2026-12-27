package xyz.robinjoon.flowbook.design.adapter.outbound.persistence

import tools.jackson.databind.JsonNode
import xyz.robinjoon.flowbook.design.application.model.Progress
import xyz.robinjoon.flowbook.design.application.model.Receipt
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.Rule
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.flow.Stage
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import java.util.UUID

/** 다시 보낸 요청에 돌려줄 결과. 규칙이 없어져도 읽을 수 있게 규칙은 이름만 남긴다. */
internal object ReceiptJson {
    private data class StoredRule(
        override val name: String,
    ) : Rule

    fun write(receipt: Receipt): String =
        storedJson.writeValueAsString(
            fields(
                "space" to receipt.space.toString(),
                "created" to receipt.created?.toString(),
                "version" to receipt.version,
                "released" to receipt.released,
                "progress" to receipt.progress?.let(::progress),
            ),
        )

    fun read(text: String): Receipt {
        val json = storedJson.readTree(text)
        return Receipt(
            space = SpaceId(UUID.fromString(json.text("space"))),
            created = json.textOrNull("created")?.let(UUID::fromString),
            version = json.get("version")?.intValue(),
            released = json.get("released")?.intValue(),
            progress = json.get("progress")?.let(::progress),
        )
    }

    private fun progress(progress: Progress) =
        fields(
            "stage" to progress.stage?.name,
            "left" to progress.left,
            "warnings" to progress.warnings.map(::finding),
            "restyled" to progress.restyled.map { it.value },
        )

    private fun progress(json: JsonNode) =
        Progress(
            json.textOrNull("stage")?.let { enumValueOf<Stage>(it) },
            json.entries("left", JsonNode::intValue),
            json.items("warnings", ::finding),
            json.texts("restyled").map(::NodeId),
        )

    private fun finding(finding: Finding) = fields("rule" to finding.rule.name, "target" to finding.target, "values" to finding.values)

    private fun finding(json: JsonNode) = Finding(StoredRule(json.text("rule")), json.texts("target"), json.texts("values"))
}

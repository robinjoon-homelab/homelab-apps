package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.flag
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.text
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.textOrNull
import xyz.robinjoon.flowbook.design.application.model.FlowAim
import xyz.robinjoon.flowbook.design.application.model.FlowWrite
import xyz.robinjoon.flowbook.design.application.model.KitWrite
import xyz.robinjoon.flowbook.design.application.model.Receipt
import xyz.robinjoon.flowbook.design.application.model.Requester
import xyz.robinjoon.flowbook.design.application.port.input.WriteFlowUseCase
import xyz.robinjoon.flowbook.design.application.port.input.WriteKitUseCase
import xyz.robinjoon.flowbook.design.domain.flow.FlowLabel

internal class WriteTool(
    private val flows: WriteFlowUseCase,
    private val kits: WriteKitUseCase,
) : McpTool {
    override val definition =
        ToolDefinition(
            name = "write",
            description =
                "Change one flow or one kit; all ops apply or none do. base is the version you read. If someone changed the same " +
                    "things since, nothing is saved and you get their current values. Rejections name the op (0-based), rule and place. " +
                    "Read grammar before your first write.",
            properties =
                mapOf(
                    "flow" to string("flow id"),
                    "space" to string("new flow: space id or slug, with path and title, no base"),
                    "path" to string("like notes/main"),
                    "title" to string(),
                    "kit" to string("kit: space id or slug"),
                    "base" to integer(),
                    "opId" to string("required unless dryRun; unique per change, resend the same to retry safely"),
                    "ops" to
                        objects(
                            "Flow: {node:{}} add or replace; {drop:node}; {use_kit:n|\"latest\"}; {frame:phone|tablet|desktop}; " +
                                "{screen:node,body:markup}; " +
                                "{edit:node,after|before|into|replace|remove:el,slot?,body?} one change to a screen; " +
                                "{state:node,changes:[]}; {set:\"node/el\",inputs?:{},state?,go?,stay?}; {erase:node}. " +
                                "Kit: {token:{}}; {part:{}}; {drop:{part|token:id}}; {publish:true}",
                        ),
                    "summary" to string("why, for the history"),
                    "answering" to string("comment thread this change answers"),
                    "dryRun" to boolean("judge only, save nothing"),
                ),
            required = listOf("ops"),
            readOnly = false,
        )

    override fun call(
        input: JsonInput,
        requester: Requester,
    ): Map<String, Any?> {
        val ops = input.children("ops")
        if (ops.size !in 1..MAX_OPS) throw InvalidInputException("ops", listOf("1-$MAX_OPS ops"))
        val summary = input.textOrNull("summary")
        if (summary != null &&
            summary.length > MAX_SUMMARY
        ) {
            throw InvalidInputException("summary", listOf("at most $MAX_SUMMARY characters"))
        }
        val dryRun = input.flag("dryRun")
        val mark = if (dryRun) null else RequestMarks.of(definition.name, input)
        val answering = if (input.has("answering")) input.thread("answering") else null
        val receipt: Receipt =
            if (input.has("kit")) {
                only(input, "kit", "base")
                kits.write(requester, KitWrite(input.text("kit"), input.intOrNull("base"), ops.map(KitJson::op), mark, summary))
            } else {
                flows.write(requester, FlowWrite(aim(input), FlowOpJson.ops(ops), mark, summary, answering))
            }
        return ReceiptJson.write(receipt, dryRun)
    }

    private fun aim(input: JsonInput): FlowAim =
        when {
            input.has("flow") -> {
                only(input, "flow", "base", "answering")
                FlowAim.Existing(input.flow(), input.intOrNull("base"))
            }

            input.has("space") -> {
                only(input, "space", "path", "title")
                FlowAim.New(input.text("space"), FlowLabel(input.text("title"), input.text("path")))
            }

            else -> {
                throw InvalidInputException("flow", listOf("flow, space or kit"))
            }
        }

    // 쓰지 않을 값을 받아 두면 에이전트는 반영된 줄 안다.
    private fun only(
        input: JsonInput,
        vararg names: String,
    ) {
        input.names.firstOrNull { it !in names && it !in common }?.let { name ->
            throw InvalidInputException(name, listOfNotNull(elsewhere[name]).ifEmpty { names.toList() })
        }
    }

    private companion object {
        const val MAX_OPS = 500
        const val MAX_SUMMARY = 500
        val common = setOf("opId", "ops", "summary", "dryRun")
        val elsewhere = mapOf("title" to "manage rename", "path" to "manage move")
    }
}

package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import xyz.robinjoon.flowbook.design.application.model.BodyText
import xyz.robinjoon.flowbook.design.application.model.FlowOp
import xyz.robinjoon.flowbook.design.application.model.Going
import xyz.robinjoon.flowbook.design.application.model.LocatedFinding
import xyz.robinjoon.flowbook.design.application.model.Markup
import xyz.robinjoon.flowbook.design.application.model.StateOp
import xyz.robinjoon.flowbook.design.application.port.input.RejectedException
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.screen.ElementId
import xyz.robinjoon.flowbook.design.domain.flow.screen.Position

/** 흐름의 연산과 상태의 다른 점을 읽고 적는다. */
internal object FlowOpJson {
    // 요소를 고치는 set에도 state가 있으므로 set을 먼저 본다.
    private val kinds = listOf("node", "drop", "use_kit", "frame", "screen", "set", "state", "erase")
    private val changeKinds = listOf("set", "hide", "show", "replace", "before", "after", "into")

    fun ops(items: List<JsonInput>): List<FlowOp> = items.mapIndexed(::op)

    private fun op(
        index: Int,
        json: JsonInput,
    ): FlowOp =
        when (json.kind(kinds)) {
            "node" -> FlowOp.PutNode(NodeJson.read(json.allow("node").child("node")))
            "drop" -> FlowOp.Drop(NodeId(json.allow("drop").text("drop")))
            "use_kit" -> FlowOp.UseKit(version(json.allow("use_kit")))
            "frame" -> FlowOp.UseFrame(json.allow("frame").choice("frame"))
            "screen" -> screen(index, json.allow("screen", "body"))
            "state" -> state(index, json.allow("state", "changes"))
            "set" -> set(json.allow("set", "inputs", "state", "go", "stay"))
            else -> FlowOp.Erase(NodeId(json.allow("erase").text("erase")))
        }

    private fun version(json: JsonInput): Int? = if (json.raw("use_kit")?.asString() == "latest") null else json.int("use_kit")

    private fun screen(
        index: Int,
        json: JsonInput,
    ): FlowOp {
        val node = NodeId(json.text("screen"))
        return FlowOp.DrawScreen(node, markup(json, node, index))
    }

    private fun state(
        index: Int,
        json: JsonInput,
    ): FlowOp {
        val node = NodeId(json.text("state"))
        return FlowOp.DrawState(node, json.children("changes").map { change(it, node, index) })
    }

    // `노드/요소`로 적는다. search가 주는 주소를 그대로 쓸 수 있다.
    private fun set(json: JsonInput): FlowOp {
        val (node, element) =
            json.text("set").split('/').takeIf { it.size == 2 }
                ?: throw InvalidInputException(json.path("set"), listOf("node/el"))
        val going =
            Going(
                json
                    .textOrNull("go")
                    .orEmpty()
                    .split(' ')
                    .filter { it.isNotEmpty() },
                json.textOrNull("stay"),
            )
        return FlowOp.SetElement(
            node = NodeId(node),
            element = ElementId(element),
            inputs = json.values("inputs"),
            state = json.choiceOrNull("state"),
            going = going.takeIf { json.has("go") || json.has("stay") },
        )
    }

    private fun change(
        json: JsonInput,
        node: NodeId,
        index: Int,
    ): StateOp {
        val kind = json.kind(changeKinds)
        val target = ElementId(json.text(kind))
        return when (kind) {
            "set" -> StateOp.Change(target, inputs(json.allow("set", "inputs", "state")), json.choiceOrNull("state"))
            "hide" -> StateOp.Hide(target).also { json.allow("hide") }
            "show" -> StateOp.Show(target).also { json.allow("show") }
            "replace" -> StateOp.Replace(target, markup(json.allow("replace", "body"), node, index))
            "before" -> StateOp.Insert(target, Position.Before, markup(json.allow("before", "body"), node, index))
            "after" -> StateOp.Insert(target, Position.After, markup(json.allow("after", "body"), node, index))
            else -> StateOp.Insert(target, Position.Into(json.allow("into", "slot", "body").text("slot")), markup(json, node, index))
        }
    }

    // 상태에는 화면과 다른 값만 적으므로 지운다는 뜻의 null을 받지 않는다.
    private fun inputs(json: JsonInput): Map<String, String?> {
        val values = json.values("inputs")
        values.entries
            .firstOrNull {
                it.value == null
            }?.let { throw InvalidInputException(json.path("inputs/${it.key}"), listOf("string", "true", "false")) }
        return values
    }

    private fun markup(
        json: JsonInput,
        node: NodeId,
        op: Int,
    ): List<Markup> =
        try {
            MarkupParser.parse(json.text("body"))
        } catch (exception: MarkupException) {
            val finding = Finding(exception.rule, listOf(node.value), listOf("${exception.line}", "${exception.column}"))
            throw RejectedException(listOf(LocatedFinding(finding, op))).apply { initCause(exception) }
        }

    fun write(body: BodyText): Map<String, Any> =
        when (body) {
            is BodyText.Screen -> mapOf("body" to body.body.toText())
            is BodyText.State -> mapOf("changes" to body.changes.map(::change))
        }

    private fun change(op: StateOp): Map<String, Any?> =
        when (op) {
            is StateOp.Change -> mapOf("set" to op.target.value) + compact("inputs" to op.inputs, "state" to op.state?.code)
            is StateOp.Hide -> mapOf("hide" to op.target.value)
            is StateOp.Show -> mapOf("show" to op.target.value)
            is StateOp.Replace -> mapOf("replace" to op.target.value, "body" to op.body.toText())
            is StateOp.Insert -> position(op) + ("body" to op.body.toText())
        }

    private fun position(op: StateOp.Insert): Map<String, String> =
        when (val position = op.position) {
            Position.Before -> mapOf("before" to op.target.value)
            Position.After -> mapOf("after" to op.target.value)
            is Position.Into -> mapOf("into" to op.target.value, "slot" to position.slot)
        }
}

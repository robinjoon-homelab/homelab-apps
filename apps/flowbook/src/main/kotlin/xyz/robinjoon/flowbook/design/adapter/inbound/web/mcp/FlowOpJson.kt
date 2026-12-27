package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import xyz.robinjoon.flowbook.design.adapter.inbound.web.compact
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.text
import xyz.robinjoon.flowbook.design.adapter.outbound.persistence.textOrNull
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
    private val kinds = listOf("node", "drop", "use_kit", "frame", "screen", "edit", "set", "state", "erase")
    private val changeKinds = listOf("set", "hide", "show", "replace", "before", "after", "into")
    private val editKinds = listOf("before", "after", "into", "replace", "remove")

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
            "edit" -> edit(index, json)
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

    private fun edit(
        index: Int,
        json: JsonInput,
    ): FlowOp {
        val node = NodeId(json.text("edit"))
        val kind = json.kind(editKinds)
        val change =
            if (kind == "remove") {
                StateOp.Replace(ElementId(json.allow("edit", "remove").text("remove")), emptyList())
            } else {
                placing(kind, json.allow("edit", *namesOf(kind)), node, index)
            }
        return FlowOp.EditScreen(node, change)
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
        return when (kind) {
            "set" -> change(json.allow("set", "inputs", "state"))
            "hide" -> StateOp.Hide(ElementId(json.allow("hide").text("hide")))
            "show" -> StateOp.Show(ElementId(json.allow("show").text("show")))
            else -> placing(kind, json.allow(*namesOf(kind)), node, index)
        }
    }

    private fun change(json: JsonInput): StateOp =
        StateOp.Change(ElementId(json.text("set")), json.values("inputs"), json.choiceOrNull("state"))

    private fun namesOf(kind: String): Array<String> = if (kind == "into") arrayOf(kind, "slot", "body") else arrayOf(kind, "body")

    /** 요소를 새로 놓는 변경. 화면을 고치는 edit과 상태의 changes가 같은 문법을 쓴다. */
    private fun placing(
        kind: String,
        json: JsonInput,
        node: NodeId,
        op: Int,
    ): StateOp {
        val body = markup(json, node, op)
        val target = ElementId(json.text(kind))
        return when (kind) {
            "replace" -> StateOp.Replace(target, body)
            "before" -> StateOp.Insert(target, Position.Before, body)
            "after" -> StateOp.Insert(target, Position.After, body)
            else -> StateOp.Insert(target, Position.Into(json.text("slot")), body)
        }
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

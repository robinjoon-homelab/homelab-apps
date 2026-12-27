package xyz.robinjoon.flowbook.design.domain.flow

import xyz.robinjoon.flowbook.design.domain.Input
import xyz.robinjoon.flowbook.design.domain.InputType
import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.PartCatalog
import xyz.robinjoon.flowbook.design.domain.PartId
import xyz.robinjoon.flowbook.design.domain.PartSpec
import xyz.robinjoon.flowbook.design.domain.PartState
import xyz.robinjoon.flowbook.design.domain.Role
import xyz.robinjoon.flowbook.design.domain.Slot
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.Verdict
import xyz.robinjoon.flowbook.design.domain.accepted
import xyz.robinjoon.flowbook.design.domain.flow.graph.Description
import xyz.robinjoon.flowbook.design.domain.flow.graph.Node
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeKind
import xyz.robinjoon.flowbook.design.domain.flow.graph.ScreenContent
import xyz.robinjoon.flowbook.design.domain.flow.graph.StateKind
import xyz.robinjoon.flowbook.design.domain.flow.graph.Transition
import xyz.robinjoon.flowbook.design.domain.flow.graph.TransitionId
import xyz.robinjoon.flowbook.design.domain.flow.graph.Trigger
import xyz.robinjoon.flowbook.design.domain.flow.screen.Body
import xyz.robinjoon.flowbook.design.domain.flow.screen.Connection
import xyz.robinjoon.flowbook.design.domain.flow.screen.Display
import xyz.robinjoon.flowbook.design.domain.flow.screen.Element
import xyz.robinjoon.flowbook.design.domain.flow.screen.ElementId
import xyz.robinjoon.flowbook.design.domain.flow.screen.Exemption
import xyz.robinjoon.flowbook.design.domain.flow.screen.PartUse
import xyz.robinjoon.flowbook.design.domain.flow.screen.Piece
import xyz.robinjoon.flowbook.design.domain.flow.screen.PieceKind
import java.util.UUID

val space = SpaceId(UUID.fromString("0b6f6f0e-5d0a-4a51-9d6e-6a4f6f1c2d01"))
private val flowId = FlowId(UUID.fromString("0b6f6f0e-5d0a-4a51-9d6e-6a4f6f1c2d02"))

val screen = NodeKind.Screen(ScreenContent.NONE)

fun node(
    id: String,
    kind: NodeKind,
    vararg transitions: Transition,
) = Node(NodeId(id), kind, Description("노드 $id", "테스트"), transitions = transitions.toList())

fun go(
    id: String,
    to: String,
    trigger: Trigger = Trigger.SYSTEM,
) = Transition(TransitionId(id), NodeId(to), trigger, id)

val flowLabel = FlowLabel("시험 흐름", "test/flow")

fun newFlow(): Flow = Flow.start(flowId, space, flowLabel)

fun Flow.draw(vararg bodies: Pair<String, Body>): Verdict<Flow> =
    change(bodies.map { (node, body) -> FlowChange.DrawBody(NodeId(node), body) })

/** 규칙 하나씩 시험하기 좋은 최소 부품. */
val catalog =
    PartCatalog(
        space,
        1,
        listOf(
            PartSpec(PartId("label"), Role.BODY, listOf(Input("text", InputType.Text))),
            PartSpec(
                PartId("button"),
                Role.ACTION,
                listOf(
                    Input("label", InputType.Text, required = true),
                    Input("tone", InputType.Choice(listOf("plain", "danger")), required = true, default = InputValue.Text("plain")),
                    Input("wide", InputType.Flag),
                    Input("icon", InputType.Image),
                ),
                states = setOf(PartState.DISABLED, PartState.BUSY),
            ),
            PartSpec(PartId("box"), Role.LAYOUT, slots = listOf(Slot("content", Role.entries.toSet()))),
            PartSpec(PartId("card"), Role.GROUP, slots = listOf(Slot("actions", setOf(Role.ACTION, Role.LINK)))),
        ),
    )

/** 화면 [screens]개가 차례로 이어지고 화면마다 상태 하나(`<화면>-state`)가 붙은, 설계를 마친 흐름. */
fun designedFlow(screens: Int = 1): Flow {
    val names = (1..screens).map { "s$it" }
    val pages =
        names.flatMapIndexed { index, name ->
            val next = names.getOrElse(index + 1) { "end" }
            listOf(
                node(name, screen, go("$name-next", next, Trigger.USER), go("$name-wait", "$name-state")),
                node("$name-state", NodeKind.State(NodeId(name), StateKind.OTHER), go("$name-back", name, Trigger.USER)),
            )
        }
    val nodes = listOf(node("start", NodeKind.Start, go("open", "s1"))) + pages + node("end", NodeKind.End)
    return newFlow().change(listOf(FlowChange.UseKit(catalog)) + nodes.map(FlowChange::PutNode)).accepted()
}

fun label(
    id: String,
    visible: Boolean = true,
    text: String = id,
) = PartUse(ElementId(id), PartId("label"), mapOf("text" to InputValue.Text(text)), display = Display(visible = visible))

fun labels(
    count: Int,
    visible: Boolean = true,
): List<PartUse> = (1..count).map { label("label-$it", visible) }

fun button(
    id: String,
    vararg transitions: String,
) = PartUse(
    ElementId(id),
    PartId("button"),
    mapOf("label" to InputValue.Text(id)),
    connection = Connection(transitions.map(::TransitionId)),
)

fun box(
    id: String,
    vararg children: Element,
) = PartUse(ElementId(id), PartId("box"), slots = mapOf("content" to children.toList()))

fun exemption(
    id: String,
    vararg pieces: Piece = arrayOf(Piece(PieceKind.VECTOR, "M0 0L9 9")),
) = Exemption(ElementId(id), "서명은 손으로 그려야 한다", listOf(PartId("label")), pieces.toList())

package xyz.robinjoon.flowbook.design.domain.flow

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.IdRule
import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.Role
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.accepted
import xyz.robinjoon.flowbook.design.domain.flow.graph.Frame
import xyz.robinjoon.flowbook.design.domain.flow.graph.GapRule
import xyz.robinjoon.flowbook.design.domain.flow.graph.Node
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeKind
import xyz.robinjoon.flowbook.design.domain.flow.graph.ScreenContent
import xyz.robinjoon.flowbook.design.domain.flow.graph.StructureRule
import xyz.robinjoon.flowbook.design.domain.flow.graph.TransitionId
import xyz.robinjoon.flowbook.design.domain.flow.graph.Trigger
import xyz.robinjoon.flowbook.design.domain.flow.screen.Body
import xyz.robinjoon.flowbook.design.domain.flow.screen.Connection
import xyz.robinjoon.flowbook.design.domain.flow.screen.Edit
import xyz.robinjoon.flowbook.design.domain.flow.screen.ElementId
import xyz.robinjoon.flowbook.design.domain.flow.screen.Position
import xyz.robinjoon.flowbook.design.domain.flow.screen.ScreenBody
import xyz.robinjoon.flowbook.design.domain.flow.screen.ScreenRule
import xyz.robinjoon.flowbook.design.domain.flow.screen.StateBody
import xyz.robinjoon.flowbook.design.domain.rejected
import java.time.Instant
import java.util.UUID

class FlowTest {
    private val designed = designedFlow()
    private val next = button("go", "s1-next")
    private val screenBody = "s1" to ScreenBody(listOf(next))
    private val stateBody = "s1-state" to StateBody(listOf(Edit.Insert(ElementId("go"), Position.After, listOf(button("back", "s1-back")))))
    private val drawn = designed.draw(screenBody).accepted()

    @Test
    fun `새 흐름은 설계 단계이고 채울 조건을 모두 알려 준다`() {
        assertThat(newFlow().stage).isEqualTo(Stage.DESIGN)
        assertThat(newFlow().gaps)
            .containsExactly(Finding(GapRule.START_MISSING), Finding(GapRule.END_MISSING), Finding(StageRule.KIT_MISSING))
    }

    @Test
    fun `빈틈이 없고 필요한 역할의 부품이 있으면 화면 단계다`() {
        val needy = designed.firstScreen().copy(needs = setOf(Role.ACTION, Role.CHART, Role.TABLE))
        val lacking = designed.change(listOf(FlowChange.PutNode(needy))).accepted()

        assertThat(designed.stage).isEqualTo(Stage.SCREENS)
        assertThat(lacking.stage).isEqualTo(Stage.DESIGN)
        assertThat(lacking.gaps).containsExactly(Finding(StageRule.ROLE_MISSING, listOf("s1"), listOf("CHART", "TABLE")))
    }

    @Test
    fun `본문을 모두 그리고 사용자 이동을 모두 연결하면 완성이다`() {
        assertThat(designed.remaining).containsExactly(remaining("s1"), remaining("s1-state"))
        assertThat(drawn.stage).isEqualTo(Stage.SCREENS)
        assertThat(drawn.remaining).containsExactly(remaining("s1-state"))

        val complete = drawn.draw(stateBody).accepted()

        assertThat(complete.remaining).isEmpty()
        assertThat(complete.stage).isEqualTo(Stage.COMPLETE)
    }

    @Test
    fun `이동은 나가는 노드의 본문에서 보이는 요소에 연결해야 완성된다`() {
        val missing = Finding(StageRule.TRANSITION_NOT_CONNECTED, listOf("s1", "s1-next"))
        val hidden = "s1" to ScreenBody(listOf(label("title"), next.withVisible(false)))
        val nested = "s1" to ScreenBody(listOf(label("title"), box("outer", next).withVisible(false)))
        val shownInState =
            "s1-state" to
                StateBody(
                    listOf(Edit.Show(ElementId("go")), Edit.Insert(ElementId("title"), Position.After, listOf(button("back", "s1-back")))),
                )

        assertThat(designed.draw(hidden, shownInState).accepted().remaining).containsExactly(missing)
        assertThat(designed.draw(nested).accepted().remaining).contains(missing)
        assertThat(designed.draw(screenBody).accepted().remaining).doesNotContain(missing)
    }

    @Test
    fun `사용자가 일으키지 않는 이동은 연결하지 않아도 된다`() {
        assertThat(designed.firstScreen().transitions.map { it.trigger }).containsExactly(Trigger.USER, Trigger.SYSTEM)
        assertThat(drawn.draw(stateBody).accepted().stage).isEqualTo(Stage.COMPLETE)
    }

    @Test
    fun `설계 단계에서는 본문을 거절하고 남은 조건을 모두 돌려준다`() {
        val unfinished = designed.change(listOf(FlowChange.RemoveNode(NodeId("end")))).accepted()

        assertThat(unfinished.draw(screenBody).rejected())
            .containsExactly(Finding(GapRule.END_MISSING), Finding(GapRule.TARGET_MISSING, listOf("s1", "s1-next"), listOf("end")))
        assertThat(newFlow().change(listOf(FlowChange.PutNode(node("s1", screen))) + draw(screenBody)).rejected())
            .containsExactly(Finding(GapRule.START_MISSING), Finding(GapRule.END_MISSING), Finding(StageRule.KIT_MISSING))
    }

    @Test
    fun `본문이 있으면 설계로 되돌아가는 변경을 거절하고 본문을 함께 지우면 받아들인다`() {
        val lonely = FlowChange.PutNode(node("lonely", screen))
        val smaller = FlowChange.UseKit(catalog.copy(version = 2, parts = catalog.parts.filter { it.role != Role.ACTION }))
        val needy = FlowChange.PutNode(designed.firstScreen().copy(needs = setOf(Role.ACTION)))

        assertThat(drawn.change(listOf(lonely)).rejected())
            .containsExactly(Finding(GapRule.UNREACHABLE, listOf("lonely")), Finding(GapRule.NO_WAY_TO_END, listOf("lonely")))
        assertThat(drawn.change(listOf(needy, smaller)).rejected())
            .containsExactly(
                Finding(StageRule.ROLE_MISSING, listOf("s1"), listOf("ACTION")),
                Finding(ScreenRule.UNKNOWN_PART, listOf("s1", "go"), listOf("button")),
            )
        assertThat(drawn.change(listOf(lonely, FlowChange.EraseBody(NodeId("s1")))).accepted().stage).isEqualTo(Stage.DESIGN)
    }

    @Test
    fun `여러 변경은 중간이 아니라 마지막 결과로 판정한다`() {
        val nodes = designed.content.nodes.map(FlowChange::PutNode)

        val atOnce = newFlow().change(draw(stateBody, screenBody) + nodes.reversed() + FlowChange.UseKit(catalog)).accepted()

        assertThat(atOnce.stage).isEqualTo(Stage.COMPLETE)
    }

    @Test
    fun `하나라도 거절되면 아무것도 바뀌지 않는다`() {
        val before = drawn.content

        val findings =
            drawn
                .change(
                    listOf(
                        FlowChange.PutNode(node("end", NodeKind.End).copy(needs = setOf(Role.BODY))),
                        FlowChange.PutNode(node("extra", screen)),
                        FlowChange.PutNode(node("extra", NodeKind.Process)),
                        FlowChange.RemoveNode(NodeId("phantom")),
                        FlowChange.EraseBody(NodeId("s1-state")),
                    ),
                ).rejected()

        assertThat(findings)
            .containsExactly(
                Finding(IdRule.DUPLICATE_ID, listOf("extra")),
                Finding(IdRule.UNKNOWN_ID, listOf("phantom")),
                Finding(IdRule.UNKNOWN_ID, listOf("s1-state")),
            )
        assertThat(drawn.content).isEqualTo(before)
    }

    @Test
    fun `노드를 지우면 본문도 지우고 상태가 남은 화면은 지울 수 없다`() {
        val complete = drawn.draw(stateBody).accepted()
        val withoutState = complete.firstScreen().let { it.copy(transitions = it.transitions.take(1)) }

        val smaller = complete.change(listOf(FlowChange.RemoveNode(NodeId("s1-state")), FlowChange.PutNode(withoutState))).accepted()

        assertThat(smaller.content.bodies.keys).containsExactly(NodeId("s1"))
        assertThat(complete.change(listOf(FlowChange.RemoveNode(NodeId("s1")))).rejected())
            .containsExactly(Finding(StructureRule.STATE_WITHOUT_SCREEN, listOf("s1-state"), listOf("s1")))
    }

    @Test
    fun `본문은 종류가 맞는 노드에만 붙는다`() {
        val state = StateBody(listOf(Edit.Hide(ElementId("go"))))

        assertThat(drawn.draw("s1-state" to ScreenBody(listOf(label("a"))), "end" to state, "ghost" to state).rejected())
            .containsExactly(
                Finding(ScreenRule.BODY_NOT_ALLOWED, listOf("s1-state")),
                Finding(ScreenRule.BODY_NOT_ALLOWED, listOf("end")),
                Finding(IdRule.UNKNOWN_ID, listOf("ghost")),
            )
    }

    @Test
    fun `본문이 쓰는 이동을 그래프에서 지우는 변경을 거절한다`() {
        val renamed =
            designed.firstScreen().let {
                it.copy(
                    transitions =
                        it.transitions.map { t ->
                            t.copy(id = TransitionId("${t.id}-2"))
                        },
                )
            }

        assertThat(drawn.change(listOf(FlowChange.PutNode(renamed))).rejected())
            .containsExactly(Finding(ScreenRule.FOREIGN_TRANSITION, listOf("s1", "go"), listOf("s1-next")))
    }

    @Test
    fun `저장한 내용을 복원하면 같은 흐름이다`() {
        val complete = drawn.draw(stateBody).accepted()

        val restored = Flow.restore(stored(complete.content))

        assertThat(restored.content).isEqualTo(complete.content)
        assertThat(restored.stage).isEqualTo(Stage.COMPLETE)
        assertThat(restored.violations).isEmpty()
    }

    @Test
    fun `지금 규칙을 어긴 흐름도 복원해 어긴 점을 보여 주고 고치면 받아들인다`() {
        val crowded = ScreenBody(listOf(next, exemption("sign")))
        val ratio = Finding(ScreenRule.EXEMPTION_RATIO_EXCEEDED, listOf("s1"), listOf("1", "2"))

        val restored = Flow.restore(stored(designed.content.copy(bodies = mapOf(NodeId("s1") to crowded))))

        assertThat(restored.violations).containsExactly(ratio)
        assertThat(restored.stage).isEqualTo(Stage.SCREENS)
        assertThat(restored.draw(stateBody).rejected()).contains(ratio)
        assertThat(restored.draw(screenBody).accepted().violations).isEmpty()
    }

    @Test
    fun `노드를 구별할 수 없거나 붙을 노드가 없는 본문은 깨진 저장으로 본다`() {
        val twice = FlowContent(nodes = List(2) { node("a", screen) })
        val orphan = FlowContent(bodies = mapOf(NodeId("a") to screenBody.second))

        for (broken in listOf(twice, orphan)) {
            assertThatThrownBy { Flow.restore(stored(broken)) }.isInstanceOf(IllegalArgumentException::class.java)
        }
    }

    @Test
    fun `내용을 바꿀 때만 버전이 늘고 이전 내용으로 되돌리는 것도 새 버전이다`() {
        val renamed = drawn.relabel(FlowLabel("새 제목", "moved/flow")).trash(Instant.EPOCH).untrash()

        assertThat(listOf(newFlow(), designed, drawn, renamed).map { it.version }).containsExactly(0, 1, 2, 2)
        val reverted = renamed.revert(designed.content).accepted()
        assertThat(reverted.version).isEqualTo(3)
        assertThat(reverted.content).isEqualTo(designed.content)
        assertThat(reverted.label.path).isEqualTo("moved/flow")
    }

    @Test
    fun `휴지통에 다시 버려도 처음 버린 시각을 지킨다`() {
        assertThat(drawn.trash(Instant.EPOCH).trash(Instant.MAX).trashedAt).isEqualTo(Instant.EPOCH)
    }

    @Test
    fun `요소 하나의 입력값과 이동만 고친다`() {
        val inputs = mapOf("label" to InputValue.Text("다음"), "wide" to InputValue.Flag(true))
        val change = FlowChange.SetElement(NodeId("s1"), ElementId("go"), inputs)
        val nested = designed.draw("s1" to ScreenBody(listOf(box("outer", next)))).accepted()

        val edited = nested.change(listOf(change)).accepted()
        val stay = Connection(reasonForNone = "준비 중")
        val cleared = edited.change(listOf(change.copy(inputs = mapOf("wide" to null), connection = stay))).accepted()

        assertThat(edited.drawn(NodeId("s1"))).isEqualTo(ScreenBody(listOf(box("outer", next.copy(inputs = inputs)))))
        assertThat(cleared.drawn(NodeId("s1")))
            .isEqualTo(ScreenBody(listOf(box("outer", next.copy(inputs = inputs - "wide", connection = stay)))))
    }

    @Test
    fun `상태에서는 새로 놓은 요소를 그 자리에서 고치고 물려받은 요소는 입력값만 바꾼다`() {
        val complete = drawn.draw(stateBody).accepted()
        val text = mapOf("label" to InputValue.Text("다시"))

        fun set(
            element: String,
            connection: Connection? = null,
        ) = FlowChange.SetElement(NodeId("s1-state"), ElementId(element), text, connection = connection)

        val edited = complete.change(listOf(set("back"), set("go"))).accepted()

        val inserted = Edit.Insert(ElementId("go"), Position.After, listOf(button("back", "s1-back").copy(inputs = text)))
        assertThat(edited.content.bodies[NodeId("s1-state")])
            .isEqualTo(StateBody(listOf(inserted, Edit.Change(ElementId("go"), text))))
        assertThat(complete.change(listOf(set("go", Connection(reasonForNone = "x")))).rejected())
            .containsExactly(Finding(IdRule.UNKNOWN_ID, listOf("s1-state", "go")))
    }

    @Test
    fun `없는 요소와 예외의 입력값은 고칠 수 없다`() {
        val signed = designed.draw("s1" to ScreenBody(labels(9) + exemption("sign"))).accepted()

        fun set(element: String) = FlowChange.SetElement(NodeId("s1"), ElementId(element), mapOf("text" to InputValue.Text("x")))

        assertThat(signed.change(listOf(set("ghost"), set("sign"))).rejected())
            .containsExactly(
                Finding(IdRule.UNKNOWN_ID, listOf("s1", "ghost")),
                Finding(ScreenRule.UNKNOWN_INPUT, listOf("s1", "sign", "text")),
            )
    }

    @Test
    fun `읽은 뒤에 바뀐 대상을 고치거나 참조하면 겹친 곳을 알려 준다`() {
        val end = node("end", NodeKind.End).copy(needs = setOf(Role.BODY))
        val movedEnd = designed.change(listOf(FlowChange.PutNode(end))).accepted()
        val base = designed.content

        assertThat(designed.overlaps(draw(screenBody), base)).isEmpty()
        assertThat(movedEnd.overlaps(draw(screenBody), base)).isEmpty()
        assertThat(movedEnd.overlaps(listOf(FlowChange.PutNode(designed.firstScreen())), base))
            .containsExactly(FlowTarget.OfNode(NodeId("end")))
        assertThat(drawn.overlaps(draw(screenBody), base)).containsExactly(FlowTarget.OfBody(NodeId("s1")))
        assertThat(drawn.overlaps(draw(stateBody), base)).containsExactly(FlowTarget.OfBody(NodeId("s1")))
        val upgraded = designed.change(listOf(FlowChange.UseKit(catalog.copy(version = 2)))).accepted()
        assertThat(upgraded.overlaps(draw(screenBody), base)).containsExactly(FlowTarget.OfKit)
    }

    @Test
    fun `다른 스페이스의 디자인 시스템은 쓸 수 없다`() {
        assertThatThrownBy { newFlow().change(listOf(FlowChange.UseKit(catalog.copy(space = SpaceId(UUID(0, 1)))))) }
            .isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `화면 크기는 판정에 쓰지 않고 화면마다 바꿀 수 있다`() {
        val complete = drawn.draw(stateBody).accepted()
        val phone = complete.firstScreen().copy(kind = NodeKind.Screen(ScreenContent.NONE, Frame.PHONE))

        val resized = complete.change(listOf(FlowChange.UseFrame(Frame.TABLET), FlowChange.PutNode(phone))).accepted()

        assertThat(
            listOf(newFlow(), complete, resized).map { it.content.frame },
        ).containsExactly(Frame.DESKTOP, Frame.DESKTOP, Frame.TABLET)
        assertThat(resized.stage).isEqualTo(Stage.COMPLETE)
        assertThat(resized.content.changedSince(complete.content)).containsExactly(FlowTarget.OfFrame, FlowTarget.OfNode(NodeId("s1")))
        assertThat(resized.overlaps(listOf(FlowChange.UseFrame(Frame.PHONE)), complete.content)).containsExactly(FlowTarget.OfFrame)
    }

    @Test
    fun `받은 경고와 빈틈으로 흐름의 값을 바꿀 수 없다`() {
        val signed = ScreenBody(labels(9) + exemption("sign"))
        val warned = designedFlow(screens = 2).draw("s1" to signed, "s2" to signed).accepted()
        val lacking = designed.change(listOf(FlowChange.PutNode(designed.firstScreen().copy(needs = setOf(Role.CHART))))).accepted()

        assertThat(warned.warnings).hasSize(1).isUnmodifiable()
        assertThat(lacking.gaps.single().values).isUnmodifiable()
        assertThat(lacking.gaps.single().target).isUnmodifiable()
    }

    @Test
    fun `넘겨준 목록을 나중에 바꿔도 흐름은 변하지 않는다`() {
        val transitions = designed.firstScreen().transitions.toMutableList()
        val inputs = next.inputs.toMutableMap()
        val links = next.transitions.toMutableList()
        val children = mutableListOf(next.copy(inputs = inputs, connection = Connection(links)))
        val elements = mutableListOf(box("outer").copy(slots = mapOf("content" to children)))
        val edits = mutableListOf<Edit>(Edit.Hide(ElementId("go")), Edit.Insert(ElementId("outer"), Position.After, listOf(label("x"))))
        val changes =
            listOf(FlowChange.PutNode(designed.firstScreen().copy(transitions = transitions))) +
                draw("s1" to ScreenBody(elements), "s1-state" to StateBody(edits))
        val flow = designed.change(changes).accepted()

        transitions.clear()
        inputs["label"] = InputValue.Flag(true)
        links.clear()
        children.clear()
        elements.clear()
        edits.clear()

        assertThat(flow.graph.node(NodeId("s1"))).isEqualTo(designed.graph.node(NodeId("s1")))
        assertThat(flow.drawn(NodeId("s1"))).isEqualTo(ScreenBody(listOf(box("outer", next))))
        assertThat(flow.drawn(NodeId("s1-state"))).isEqualTo(ScreenBody(listOf(box("outer", next.withVisible(false)), label("x"))))
        assertThat(flow.content.nodes).isUnmodifiable()
        assertThat(flow.content.bodies).isUnmodifiable()
        assertThat(flow.drawn(NodeId("s1"))?.elements).isUnmodifiable()
        assertThat(flow.drawn(NodeId("s1-state"))?.elements).isUnmodifiable()
        assertThat(newFlow().gaps).isUnmodifiable()
    }

    private fun draw(vararg bodies: Pair<String, Body>): List<FlowChange> =
        bodies.map { (node, body) -> FlowChange.DrawBody(NodeId(node), body) }

    private fun stored(content: FlowContent) = FlowSnapshot(designed.id, space, flowLabel, content, 7)

    private fun Flow.firstScreen(): Node = content.nodes.single { it.id == NodeId("s1") }

    private fun remaining(node: String) = Finding(StageRule.BODY_MISSING, listOf(node))
}

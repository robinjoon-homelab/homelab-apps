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
import xyz.robinjoon.flowbook.design.domain.flow.graph.GapRule
import xyz.robinjoon.flowbook.design.domain.flow.graph.Node
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeKind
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
import java.util.UUID

class FlowTest {
    private val designed = designedFlow()
    private val next = button("go", "s1-next")
    private val screenBody = "s1" to ScreenBody(listOf(next))
    private val stateBody = "s1-state" to StateBody(listOf(Edit.Insert(ElementId("go"), Position.After, button("back", "s1-back"))))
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
        val lacking = designed.change(listOf(FlowChange.ReplaceNode(needy))).accepted()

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
                StateBody(listOf(Edit.Show(ElementId("go")), Edit.Insert(ElementId("title"), Position.After, button("back", "s1-back"))))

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
        assertThat(newFlow().change(listOf(FlowChange.AddNode(node("s1", screen))) + draw(screenBody)).rejected())
            .containsExactly(Finding(GapRule.START_MISSING), Finding(GapRule.END_MISSING), Finding(StageRule.KIT_MISSING))
    }

    @Test
    fun `본문이 있으면 설계로 되돌아가는 변경을 거절하고 본문을 함께 지우면 받아들인다`() {
        val lonely = FlowChange.AddNode(node("lonely", screen))
        val smaller = FlowChange.UseKit(catalog.copy(version = 2, parts = catalog.parts.filter { it.role != Role.ACTION }))
        val needy = FlowChange.ReplaceNode(designed.firstScreen().copy(needs = setOf(Role.ACTION)))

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
        val nodes = designed.content.nodes.map(FlowChange::AddNode)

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
                        FlowChange.ReplaceNode(node("end", NodeKind.End).copy(needs = setOf(Role.BODY))),
                        FlowChange.AddNode(node("s1", screen)),
                        FlowChange.ReplaceNode(node("ghost", screen)),
                        FlowChange.RemoveNode(NodeId("phantom")),
                        FlowChange.EraseBody(NodeId("s1-state")),
                    ),
                ).rejected()

        assertThat(findings)
            .containsExactly(
                Finding(IdRule.DUPLICATE_ID, listOf("s1")),
                Finding(IdRule.UNKNOWN_ID, listOf("ghost")),
                Finding(IdRule.UNKNOWN_ID, listOf("phantom")),
                Finding(IdRule.UNKNOWN_ID, listOf("s1-state")),
            )
        assertThat(drawn.content).isEqualTo(before)
    }

    @Test
    fun `노드를 지우면 본문도 지우고 상태가 남은 화면은 지울 수 없다`() {
        val complete = drawn.draw(stateBody).accepted()
        val withoutState = complete.firstScreen().let { it.copy(transitions = it.transitions.take(1)) }

        val smaller = complete.change(listOf(FlowChange.RemoveNode(NodeId("s1-state")), FlowChange.ReplaceNode(withoutState))).accepted()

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

        assertThat(drawn.change(listOf(FlowChange.ReplaceNode(renamed))).rejected())
            .containsExactly(Finding(ScreenRule.FOREIGN_TRANSITION, listOf("s1", "go"), listOf("s1-next")))
    }

    @Test
    fun `저장한 내용을 복원하면 같은 흐름이고 규칙을 어긴 내용은 복원하지 않는다`() {
        val complete = drawn.draw(stateBody).accepted()

        val restored = Flow.restore(complete.id, complete.space, complete.content)

        assertThat(restored.content).isEqualTo(complete.content)
        assertThat(restored.stage).isEqualTo(Stage.COMPLETE)
        assertThatThrownBy { Flow.restore(complete.id, complete.space, complete.content.copy(kit = null)) }
            .isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { Flow.restore(complete.id, complete.space, FlowContent(nodes = List(2) { node("a", screen) })) }
            .isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `다른 스페이스의 디자인 시스템은 쓸 수 없다`() {
        assertThatThrownBy { newFlow().change(listOf(FlowChange.UseKit(catalog.copy(space = SpaceId(UUID(0, 1)))))) }
            .isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `넘겨준 목록을 나중에 바꿔도 흐름은 변하지 않는다`() {
        val transitions = designed.firstScreen().transitions.toMutableList()
        val inputs = next.inputs.toMutableMap()
        val links = next.transitions.toMutableList()
        val children = mutableListOf(next.copy(inputs = inputs, connection = Connection(links)))
        val elements = mutableListOf(box("outer").copy(slots = mapOf("content" to children)))
        val edits = mutableListOf<Edit>(Edit.Hide(ElementId("go")), Edit.Insert(ElementId("outer"), Position.After, label("x")))
        val changes =
            listOf(FlowChange.ReplaceNode(designed.firstScreen().copy(transitions = transitions))) +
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

    private fun Flow.firstScreen(): Node = content.nodes.single { it.id == NodeId("s1") }

    private fun remaining(node: String) = Finding(StageRule.BODY_MISSING, listOf(node))
}

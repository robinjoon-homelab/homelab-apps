package xyz.robinjoon.flowbook.design.domain.flow

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.flow
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.PartState
import xyz.robinjoon.flowbook.design.domain.accepted
import xyz.robinjoon.flowbook.design.domain.flow.graph.GapRule
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeKind
import xyz.robinjoon.flowbook.design.domain.flow.graph.StateKind
import xyz.robinjoon.flowbook.design.domain.flow.graph.Transition
import xyz.robinjoon.flowbook.design.domain.flow.graph.Trigger
import xyz.robinjoon.flowbook.design.domain.flow.screen.Display
import xyz.robinjoon.flowbook.design.domain.flow.screen.Edit
import xyz.robinjoon.flowbook.design.domain.flow.screen.ElementId
import xyz.robinjoon.flowbook.design.domain.flow.screen.Position
import xyz.robinjoon.flowbook.design.domain.flow.screen.ScreenBody
import xyz.robinjoon.flowbook.design.domain.flow.screen.StateBody

/** 완성은 모든 화면과 상태에서 보이는 것을 눌러 끝까지 갈 수 있을 때다. */
class WaysOutTest {
    private val title = label("title")
    private val next = button("go", "s1-next")
    private val designed = designedFlow()

    @ParameterizedTest
    @EnumSource(PartState::class, names = ["DISABLED", "BUSY"])
    fun `누를 수 없는 버튼에 단 이동은 연결한 것이 아니다`(state: PartState) {
        val dead = designed.draw("s1" to ScreenBody(listOf(title, next.copy(display = Display(state))))).accepted()

        assertThat(dead.remaining).contains(Finding(StageRule.TRANSITION_NOT_CONNECTED, listOf("s1", "s1-next")))
    }

    @ParameterizedTest
    @EnumSource(PartState::class, names = ["DISABLED", "BUSY"])
    fun `화면의 버튼을 모두 막은 상태에는 할 수 있는 일이 없다`(state: PartState) {
        val stuck = flowWith(Edit.Change(ElementId("go"), emptyMap(), state), stateTransitions = emptyArray())

        assertThat(stuck.remaining).containsExactly(Finding(GapRule.USER_ACTION_MISSING, listOf("s1-state")))
    }

    @Test
    fun `누를 수 있는 이동이 제자리로만 돌아오면 완성이 아니다`() {
        val loop = go("again", "s1-state", Trigger.USER)
        val again = Edit.Insert(ElementId("go"), Position.After, listOf(button("retry", "again")))

        val trapped = flowWith(Edit.Hide(ElementId("go")), again, stateTransitions = arrayOf(loop))
        val open = flowWith(again, stateTransitions = arrayOf(loop))

        assertThat(trapped.remaining).containsExactly(Finding(GapRule.NO_WAY_TO_END, listOf("s1-state")))
        assertThat(trapped.stage).isEqualTo(Stage.SCREENS)
        assertThat(open.stage).isEqualTo(Stage.COMPLETE)
    }

    @Test
    fun `저절로 일어나는 이동은 누를 것이 없어도 길이다`() {
        val leaves = go("expired", "end")

        assertThat(flowWith(Edit.Hide(ElementId("go")), notice, stateTransitions = arrayOf(leaves)).remaining)
            .containsExactly(Finding(GapRule.USER_ACTION_MISSING, listOf("s1-state")))
        assertThat(flowWith(Edit.Hide(ElementId("go")), notice, stateTransitions = arrayOf(leaves), kind = StateKind.LOADING).stage)
            .isEqualTo(Stage.COMPLETE)
    }

    @Test
    fun `할 일이 없는 까닭을 적은 상태는 그래프의 길만 본다`() {
        val stuck = flowWith(Edit.Hide(ElementId("go")), notice, stateTransitions = emptyArray())
        val explained =
            stuck.graph
                .node(NodeId("s1-state"))
                ?.copy(skips = mapOf(GapRule.USER_ACTION_MISSING to "직원이 풀어 줄 때까지 기다린다"))

        val waived = stuck.change(listOf(FlowChange.PutNode(requireNotNull(explained)))).accepted()

        assertThat(waived.stage).isEqualTo(Stage.COMPLETE)
    }

    private val notice get() = Edit.Insert(ElementId("title"), Position.After, listOf(label("notice")))

    private fun flowWith(
        vararg edits: Edit,
        stateTransitions: Array<Transition>,
        kind: StateKind = StateKind.OTHER,
    ): Flow {
        val state = node("s1-state", NodeKind.State(NodeId("s1"), kind), *stateTransitions)
        return designed
            .change(listOf(FlowChange.PutNode(state)))
            .accepted()
            .draw("s1" to ScreenBody(listOf(title, next)), "s1-state" to StateBody(edits.toList()))
            .accepted()
    }
}

package xyz.robinjoon.flowbook.design.domain.flow.graph

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.IdRule
import xyz.robinjoon.flowbook.design.domain.Verdict
import xyz.robinjoon.flowbook.design.domain.accepted
import xyz.robinjoon.flowbook.design.domain.flow.Flow
import xyz.robinjoon.flowbook.design.domain.flow.FlowChange
import xyz.robinjoon.flowbook.design.domain.flow.go
import xyz.robinjoon.flowbook.design.domain.flow.newFlow
import xyz.robinjoon.flowbook.design.domain.flow.node
import xyz.robinjoon.flowbook.design.domain.flow.screen
import xyz.robinjoon.flowbook.design.domain.rejected

class GraphErrorsTest {
    @ParameterizedTest
    @ValueSource(strings = ["", "Orders", "주문", "a b", "a_b", "a/b"])
    fun `노드와 이동의 ID는 소문자 영숫자와 하이픈만 쓴다`(id: String) {
        assertThat(add(node(id, screen)).rejected()).containsExactly(Finding(IdRule.INVALID_ID, listOf(id)))
        assertThat(add(node("a", screen, go(id, "a"))).rejected()).containsExactly(Finding(IdRule.INVALID_ID, listOf("a", id)))
    }

    @Test
    fun `빈틈이 있어도 구조가 맞으면 저장한다`() {
        assertThat(add(node("order-list-2", screen, go("to-2", "nowhere"))).accepted().graph.nodes).hasSize(1)
    }

    @Test
    fun `노드 ID가 겹치면 거절한다`() {
        assertThat(add(node("a", screen), node("a", NodeKind.End)).rejected()).containsExactly(Finding(IdRule.DUPLICATE_ID, listOf("a")))
    }

    @Test
    fun `이동 ID는 다른 노드에 있어도 겹칠 수 없다`() {
        assertThat(add(node("a", screen, go("next", "b")), node("b", screen, go("next", "a"))).rejected())
            .containsExactly(Finding(IdRule.DUPLICATE_ID, listOf("b", "next")))
    }

    @Test
    fun `상태의 주인은 있는 화면이어야 한다`() {
        val state = node("s", NodeKind.State(NodeId("a"), StateKind.LOADING))

        assertThat(add(state, node("a", screen)).accepted().graph.nodes).hasSize(2)
        val expected = Finding(StructureRule.STATE_WITHOUT_SCREEN, listOf("s"), listOf("a"))
        assertThat(add(state).rejected()).containsExactly(expected)
        assertThat(add(state, node("a", NodeKind.Process)).rejected()).containsExactly(expected)
    }

    @Test
    fun `끝에서는 이동이 나갈 수 없다`() {
        assertThat(add(node("end", NodeKind.End)).accepted().graph.nodes).hasSize(1)
        assertThat(add(node("end", NodeKind.End, go("again", "end"))).rejected())
            .containsExactly(Finding(StructureRule.TRANSITION_FROM_END, listOf("end"), listOf("again")))
    }

    private fun add(vararg nodes: Node): Verdict<Flow> = newFlow().change(nodes.map(FlowChange::PutNode))
}

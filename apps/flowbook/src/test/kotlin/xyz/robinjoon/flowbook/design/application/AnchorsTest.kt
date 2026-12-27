package xyz.robinjoon.flowbook.design.application

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import xyz.robinjoon.flowbook.design.application.service.stateIn
import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.accepted
import xyz.robinjoon.flowbook.design.domain.flow.FlowChange
import xyz.robinjoon.flowbook.design.domain.flow.button
import xyz.robinjoon.flowbook.design.domain.flow.designedFlow
import xyz.robinjoon.flowbook.design.domain.flow.draw
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.label
import xyz.robinjoon.flowbook.design.domain.flow.screen.Edit
import xyz.robinjoon.flowbook.design.domain.flow.screen.ElementId
import xyz.robinjoon.flowbook.design.domain.flow.screen.Position
import xyz.robinjoon.flowbook.design.domain.flow.screen.ScreenBody
import xyz.robinjoon.flowbook.design.domain.flow.screen.StateBody
import xyz.robinjoon.flowbook.design.domain.thread.Anchor
import xyz.robinjoon.flowbook.design.domain.thread.TargetState

class AnchorsTest {
    @Test
    fun `댓글을 단 버전과 견주어 대상이 그대로인지 바뀌었는지 지워졌는지 안다`() {
        val state = "s1-state" to StateBody(listOf(Edit.Insert(ElementId("go"), Position.After, listOf(button("back", "s1-back")))))
        val then = designedFlow().draw("s1" to ScreenBody(listOf(label("title"), label("hint"), button("go", "s1-next"))), state).accepted()
        val renamed = FlowChange.SetElement(NodeId("s1"), ElementId("title"), mapOf("text" to InputValue.Text("새 제목")))
        val now = then.change(listOf(renamed, FlowChange.EditScreen(NodeId("s1"), Edit.Replace(ElementId("hint"), emptyList())))).accepted()

        fun state(
            node: String?,
            element: String? = null,
        ) = Anchor(then.version, node?.let(::NodeId), element?.let(::ElementId)).stateIn(then, now)

        assertThat(state("s1", "title")).isEqualTo(TargetState.CHANGED)
        assertThat(state("s1", "go")).isEqualTo(TargetState.SAME)
        assertThat(state("s1", "hint")).isEqualTo(TargetState.DELETED)
        // 상태는 화면에서 물려받은 요소까지 본다.
        assertThat(state("s1-state", "title")).isEqualTo(TargetState.CHANGED)
        assertThat(state("s1-state", "back")).isEqualTo(TargetState.SAME)
        assertThat(state("s1")).isEqualTo(TargetState.CHANGED)
        assertThat(state("end")).isEqualTo(TargetState.SAME)
        assertThat(state(null)).isEqualTo(TargetState.CHANGED)
        assertThat(Anchor(then.version).stateIn(then, then)).isEqualTo(TargetState.SAME)
    }
}

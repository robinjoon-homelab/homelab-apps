package xyz.robinjoon.flowbook.design.example

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import xyz.robinjoon.flowbook.design.adapter.outbound.look.AllowListLookVerifier
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.PartCatalog
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.accepted
import xyz.robinjoon.flowbook.design.domain.flow.Flow
import xyz.robinjoon.flowbook.design.domain.flow.FlowChange
import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import xyz.robinjoon.flowbook.design.domain.flow.FlowLabel
import xyz.robinjoon.flowbook.design.domain.flow.Stage
import xyz.robinjoon.flowbook.design.domain.flow.StageRule
import xyz.robinjoon.flowbook.design.domain.kit.Kit
import xyz.robinjoon.flowbook.design.domain.rejected
import java.util.UUID

class NotesExampleTest {
    private val space = SpaceId(UUID(0, 1))
    private val empty = Flow.start(FlowId(UUID(0, 2)), space, FlowLabel("메모 앱", "notes"))

    @Test
    fun `메모 앱을 설계부터 완성까지 만든다`() {
        val designing = empty.change(NotesFlow.nodes.map(FlowChange::PutNode)).accepted()
        assertThat(designing.stage).isEqualTo(Stage.DESIGN)
        assertThat(designing.gaps).containsExactly(Finding(StageRule.KIT_MISSING))
        assertThat(designing.change(NotesFlow.bodies).rejected()).containsExactly(Finding(StageRule.KIT_MISSING))

        val drawing = designing.change(listOf(FlowChange.UseKit(publishedCatalog()))).accepted()
        assertThat(drawing.gaps).isEmpty()
        assertThat(drawing.stage).isEqualTo(Stage.SCREENS)
        assertThat(drawing.remaining.map { it.rule }).hasSize(NotesFlow.bodies.size).containsOnly(StageRule.BODY_MISSING)

        val partly = drawing.change(NotesFlow.bodies.take(1)).accepted()
        assertThat(partly.stage).isEqualTo(Stage.SCREENS)
        assertThat(partly.remaining).hasSize(NotesFlow.bodies.size - 1)

        val complete = partly.change(NotesFlow.bodies.drop(1)).accepted()
        assertThat(complete.remaining).isEmpty()
        assertThat(complete.warnings).isEmpty()
        assertThat(complete.stage).isEqualTo(Stage.COMPLETE)
    }

    @Test
    fun `모든 변경을 한 번에 보내도 완성된다`() {
        val changes = listOf(FlowChange.UseKit(publishedCatalog())) + NotesFlow.nodes.map(FlowChange::PutNode) + NotesFlow.bodies

        assertThat(empty.change(changes).accepted().stage).isEqualTo(Stage.COMPLETE)
    }

    private fun publishedCatalog(): PartCatalog =
        Kit
            .start(space)
            .change(NotesKit.changes, AllowListLookVerifier()::verify)
            .accepted()
            .publish(AllowListLookVerifier()::unseen)
            .accepted()
            .release
            .catalog(space)
}

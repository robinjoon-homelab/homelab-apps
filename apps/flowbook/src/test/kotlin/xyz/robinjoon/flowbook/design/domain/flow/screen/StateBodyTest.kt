package xyz.robinjoon.flowbook.design.domain.flow.screen

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.IdRule
import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.PartId
import xyz.robinjoon.flowbook.design.domain.PartState
import xyz.robinjoon.flowbook.design.domain.Verdict
import xyz.robinjoon.flowbook.design.domain.accepted
import xyz.robinjoon.flowbook.design.domain.flow.Flow
import xyz.robinjoon.flowbook.design.domain.flow.box
import xyz.robinjoon.flowbook.design.domain.flow.button
import xyz.robinjoon.flowbook.design.domain.flow.designedFlow
import xyz.robinjoon.flowbook.design.domain.flow.draw
import xyz.robinjoon.flowbook.design.domain.flow.exemption
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.label
import xyz.robinjoon.flowbook.design.domain.flow.labels
import xyz.robinjoon.flowbook.design.domain.rejected

class StateBodyTest {
    private val flow = designedFlow()
    private val title = label("title")
    private val note = label("note", visible = false)
    private val base = ScreenBody(listOf(title, box("rows", label("first"), note)))
    private val text = mapOf("text" to InputValue.Text("다시"))

    @Test
    fun `다른 점을 적용한 결과를 그리고 화면 본문은 그대로 둔다`() {
        val state =
            arrayOf(
                Edit.Change(ElementId("title"), text),
                Edit.Hide(ElementId("first")),
                Edit.Show(ElementId("note")),
                Edit.Insert(ElementId("title"), Position.Before, listOf(label("above"))),
                Edit.Insert(ElementId("title"), Position.After, listOf(label("below"))),
                Edit.Insert(ElementId("rows"), Position.Into("content"), listOf(label("last"))),
            )

        val drawn = draw(*state).accepted()

        val rows = box("rows", label("first", visible = false), label("note"), label("last"))
        assertThat(
            drawn.drawn(NodeId("s1-state")),
        ).isEqualTo(ScreenBody(listOf(label("above"), title.copy(inputs = text), label("below"), rows)))
        assertThat(drawn.drawn(NodeId("s1"))).isEqualTo(base)
    }

    @Test
    fun `요소를 통째로 바꿔 넣는다`() {
        val retry = button("retry", "s1-back")

        assertThat(
            draw(Edit.Replace(ElementId("rows"), listOf(retry))).accepted().drawn(NodeId("s1-state")),
        ).isEqualTo(ScreenBody(listOf(title, retry)))
    }

    @Test
    fun `적용한 결과가 화면 본문과 같아 보이면 거절한다`() {
        val same = Finding(ScreenRule.SAME_AS_SCREEN, listOf("s1-state"), listOf("s1"))

        assertThat(draw().rejected()).containsExactly(same)
        assertThat(draw(Edit.Change(ElementId("title"), title.inputs)).rejected()).containsExactly(same)
        assertThat(draw(Edit.Hide(ElementId("note"))).rejected()).containsExactly(same)
        assertThat(draw(Edit.Hide(ElementId("title")), Edit.Show(ElementId("title"))).rejected()).containsExactly(same)
        assertThat(
            draw(Edit.Insert(ElementId("title"), Position.After, listOf(label("ghost", visible = false)))).rejected(),
        ).containsExactly(same)
        assertThat(draw(Edit.Hide(ElementId("title"))).accepted().content.bodies).hasSize(2)
    }

    @Test
    fun `부품 상태만 바꿔도 화면과 다른 모습이다`() {
        val screen = "s1" to ScreenBody(listOf(button("go", "s1-next")))

        fun state(state: PartState?) = "s1-state" to StateBody(listOf(Edit.Change(ElementId("go"), emptyMap(), state)))

        val busy = flow.draw(screen, state(PartState.BUSY)).accepted()

        assertThat(
            busy.drawn(NodeId("s1-state")),
        ).isEqualTo(ScreenBody(listOf(button("go", "s1-next").copy(display = Display(PartState.BUSY)))))
        for (same in listOf(null, PartState.DEFAULT)) {
            assertThat(flow.draw(screen, state(same)).rejected().map { it.rule }).containsExactly(ScreenRule.SAME_AS_SCREEN)
        }
    }

    @Test
    fun `모두 숨긴 상태는 빈 본문으로 보고 거절한다`() {
        assertThat(draw(Edit.Hide(ElementId("title")), Edit.Hide(ElementId("first"))).rejected())
            .containsExactly(Finding(ScreenRule.EMPTY_BODY, listOf("s1-state")))
    }

    @Test
    fun `화면 본문에 없는 요소를 가리키면 거절한다`() {
        assertThat(draw(Edit.Hide(ElementId("ghost"))).rejected()).containsExactly(Finding(IdRule.UNKNOWN_ID, listOf("s1-state", "ghost")))
    }

    @Test
    fun `예외에는 입력값도 부품 상태도 자리도 없다`() {
        val screen = "s1" to ScreenBody(labels(9) + exemption("sign"))
        val sign = ElementId("sign")
        val edits = listOf(Edit.Change(sign, text, PartState.BUSY), Edit.Insert(sign, Position.Into("content"), listOf(label("x"))))

        assertThat(flow.draw(screen, "s1-state" to StateBody(edits)).rejected())
            .containsExactly(
                Finding(ScreenRule.UNKNOWN_INPUT, listOf("s1-state", "sign", "text")),
                Finding(ScreenRule.STATE_NOT_SUPPORTED, listOf("s1-state", "sign")),
                Finding(ScreenRule.UNKNOWN_SLOT, listOf("s1-state", "sign", "content")),
            )
    }

    @Test
    fun `적용한 결과에도 부품 계약을 똑같이 적용한다`() {
        val edits =
            arrayOf(
                Edit.Change(ElementId("title"), mapOf("text" to InputValue.Flag(true))),
                Edit.Insert(ElementId("title"), Position.After, listOf(label("first"))),
                Edit.Insert(ElementId("title"), Position.Into("footer"), listOf(label("x"))),
            )

        assertThat(draw(*edits).rejected())
            .containsExactly(
                Finding(IdRule.DUPLICATE_ID, listOf("s1-state", "first")),
                Finding(ScreenRule.INPUT_MISMATCH, listOf("s1-state", "title", "text"), listOf("TEXT")),
                Finding(ScreenRule.UNKNOWN_SLOT, listOf("s1-state", "title", "footer")),
            )
    }

    @Test
    fun `상태에서는 자신의 이동과 주인 화면의 이동을 모두 연결할 수 있다`() {
        fun insert(transition: String) = Edit.Insert(ElementId("title"), Position.After, listOf(button("go", transition)))
        assertThat(draw(insert("s1-back")).accepted().content.bodies).hasSize(2)
        assertThat(draw(insert("s1-next")).accepted().content.bodies).hasSize(2)
        assertThat(
            draw(insert("open")).rejected(),
        ).containsExactly(Finding(ScreenRule.FOREIGN_TRANSITION, listOf("s1-state", "go"), listOf("open")))
    }

    @Test
    fun `화면 본문의 잘못은 상태마다 되풀이하지 않고 화면에서 한 번 알린다`() {
        val broken = ScreenBody(listOf(title, label("bad").copy(part = PartId("ghost"))))

        assertThat(flow.draw("s1" to broken, "s1-state" to StateBody(listOf(Edit.Hide(ElementId("title"))))).rejected())
            .containsExactly(Finding(ScreenRule.UNKNOWN_PART, listOf("s1", "bad"), listOf("ghost")))
    }

    @Test
    fun `주인 화면에 본문이 없으면 상태 본문을 저장할 수 없다`() {
        assertThat(flow.draw("s1-state" to StateBody(listOf(Edit.Hide(ElementId("title"))))).rejected())
            .containsExactly(Finding(ScreenRule.SCREEN_BODY_MISSING, listOf("s1-state"), listOf("s1")))
    }

    private fun draw(vararg edits: Edit): Verdict<Flow> = flow.draw("s1" to base, "s1-state" to StateBody(edits.toList()))
}

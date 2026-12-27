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
import xyz.robinjoon.flowbook.design.domain.flow.graph.TransitionId
import xyz.robinjoon.flowbook.design.domain.flow.label
import xyz.robinjoon.flowbook.design.domain.flow.labels
import xyz.robinjoon.flowbook.design.domain.rejected

class PartUseTest {
    private val flow = designedFlow(screens = 2)
    private val next = button("go", "s1-next")

    @Test
    fun `부품 계약에 맞는 본문을 저장한다`() {
        val full =
            next.copy(
                inputs =
                    next.inputs +
                        mapOf("tone" to InputValue.Text("danger"), "wide" to InputValue.Flag(true), "icon" to InputValue.Image("asset-1")),
            )

        assertThat(draw(full, label("title")).accepted().drawn(NodeId("s1"))).isEqualTo(ScreenBody(listOf(full, label("title"))))
    }

    @Test
    fun `목록에 없는 부품을 거절한다`() {
        assertThat(draw(label("title").copy(part = PartId("ghost"))).rejected())
            .containsExactly(Finding(ScreenRule.UNKNOWN_PART, listOf("title"), listOf("ghost")).at(NodeId("s1")))
    }

    @Test
    fun `부품에 없는 입력값을 거절하고 있는 이름을 알려 준다`() {
        assertThat(draw(label("title").copy(inputs = mapOf("color" to InputValue.Text("red")))).rejected())
            .containsExactly(Finding(ScreenRule.UNKNOWN_INPUT, listOf("s1", "title", "color"), listOf("text")))
    }

    @Test
    fun `형식이 다른 값을 거절하고 받을 수 있는 값을 알려 준다`() {
        val wrong =
            mapOf(
                "label" to InputValue.Flag(true),
                "tone" to InputValue.Text("loud"),
                "wide" to InputValue.Text("true"),
                "icon" to InputValue.Text("asset-1"),
            )

        assertThat(draw(next.copy(inputs = wrong)).rejected())
            .containsExactly(
                Finding(ScreenRule.INPUT_MISMATCH, listOf("s1", "go", "label"), listOf("TEXT")),
                Finding(ScreenRule.INPUT_MISMATCH, listOf("s1", "go", "tone"), listOf("plain", "danger")),
                Finding(ScreenRule.INPUT_MISMATCH, listOf("s1", "go", "wide"), listOf("FLAG")),
                Finding(ScreenRule.INPUT_MISMATCH, listOf("s1", "go", "icon"), listOf("IMAGE")),
            )
    }

    @Test
    fun `기본값이 없는 필수 입력값이 빠지면 거절한다`() {
        assertThat(draw(next.copy(inputs = emptyMap())).rejected())
            .containsExactly(Finding(ScreenRule.INPUT_MISSING, listOf("s1", "go", "label"), listOf("TEXT")))
    }

    @Test
    fun `부품에 없는 자리와 자리가 받지 않는 역할을 거절한다`() {
        val card = PartUse(ElementId("card"), PartId("card"), slots = mapOf("actions" to listOf(next)))

        assertThat(draw(card).accepted().drawn(NodeId("s1"))).isEqualTo(ScreenBody(listOf(card)))
        assertThat(draw(card.copy(slots = mapOf("footer" to listOf(next)))).rejected())
            .containsExactly(Finding(ScreenRule.UNKNOWN_SLOT, listOf("s1", "card", "footer")))
        assertThat(draw(card.copy(slots = mapOf("actions" to listOf(label("title"))))).rejected())
            .containsExactly(Finding(ScreenRule.ROLE_NOT_ACCEPTED, listOf("s1", "title"), listOf("ACTION", "LINK")))
    }

    @Test
    fun `자리에 겹겹이 들어 있거나 숨긴 요소도 똑같이 검사한다`() {
        val hidden = label("title", visible = false).copy(part = PartId("ghost"))

        assertThat(draw(next, box("outer", box("inner", hidden))).rejected())
            .containsExactly(Finding(ScreenRule.UNKNOWN_PART, listOf("s1", "title"), listOf("ghost")))
    }

    @Test
    fun `조작하는 부품에는 이동이나 이동이 없는 이유가 있어야 한다`() {
        val idle = button("copy")

        assertThat(draw(idle).rejected()).containsExactly(Finding(ScreenRule.CONNECTION_MISSING, listOf("s1", "copy")))
        assertThat(draw(idle.copy(connection = Connection(reasonForNone = " "))).rejected())
            .containsExactly(Finding(ScreenRule.CONNECTION_MISSING, listOf("s1", "copy")))
        assertThat(draw(idle.copy(connection = Connection(reasonForNone = "화면 안에서 주소만 복사한다"))).accepted().warnings).isEmpty()
        assertThat(draw(next).accepted().warnings).isEmpty()
    }

    @Test
    fun `시스템이 일으키는 이동만 단 버튼은 이동이 없는 것과 같다`() {
        assertThat(draw(button("go", "s1-wait")).rejected()).containsExactly(Finding(ScreenRule.CONNECTION_MISSING, listOf("s1", "go")))
        assertThat(draw(button("go", "s1-wait", "s1-next")).accepted().warnings).isEmpty()
    }

    @Test
    fun `본문은 64겹까지 받고 더 깊으면 거절한다`() {
        fun nested(depth: Int) = (2..depth).fold<Int, Element>(next) { inner, level -> box("box-$level", inner) }
        val tooDeep = Finding(ScreenRule.BODY_TOO_DEEP, listOf("s1"), listOf("64"))

        assertThat(draw(nested(64)).accepted().content.bodies).hasSize(1)
        assertThat(draw(nested(65)).rejected()).containsExactly(tooDeep)
        assertThat(draw(nested(100_000)).rejected()).containsExactly(tooDeep)
    }

    @Test
    fun `상태에서 끼워 넣어 64겹을 넘어도 거절한다`() {
        val deep = (2..64).fold<Int, Element>(next) { inner, level -> box("box-$level", inner) }
        val insert = Edit.Insert(ElementId("box-2"), Position.Into("content"), listOf(box("more", label("bottom"))))

        assertThat(flow.draw("s1" to ScreenBody(listOf(deep)), "s1-state" to StateBody(listOf(insert))).rejected())
            .containsExactly(Finding(ScreenRule.BODY_TOO_DEEP, listOf("s1-state"), listOf("64")))
    }

    @Test
    fun `부품이 갖춘 상태만 쓸 수 있고 기본 상태는 늘 쓸 수 있다`() {
        assertThat(draw(next.copy(display = Display(PartState.BUSY))).accepted().warnings).isEmpty()
        assertThat(draw(label("title").copy(display = Display(PartState.DEFAULT))).accepted().warnings).isEmpty()
        assertThat(draw(next.copy(display = Display(PartState.SELECTED))).rejected())
            .containsExactly(Finding(ScreenRule.STATE_NOT_SUPPORTED, listOf("s1", "go"), listOf("DISABLED", "BUSY")))
    }

    @Test
    fun `다른 노드에서 나가는 이동이나 없는 이동을 연결하면 거절한다`() {
        val row = label("row").copy(connection = Connection(listOf("s1-next", "s2-next", "s1-back", "ghost").map(::TransitionId)))
        val drawing = exemption("drawing").copy(transitions = listOf(TransitionId("s2-next")))

        assertThat(draw(row, drawing, *labels(9).toTypedArray()).rejected())
            .containsExactly(
                Finding(ScreenRule.FOREIGN_TRANSITION, listOf("s1", "row"), listOf("s2-next", "s1-back", "ghost")),
                Finding(ScreenRule.FOREIGN_TRANSITION, listOf("s1", "drawing"), listOf("s2-next")),
            )
    }

    @Test
    fun `한 본문 안에서 요소 ID는 형식에 맞고 겹치지 않아야 한다`() {
        assertThat(draw(label("Title"), label("a"), box("inner", label("a"))).rejected())
            .containsExactly(Finding(IdRule.INVALID_ID, listOf("s1", "Title")), Finding(IdRule.DUPLICATE_ID, listOf("s1", "a")))
        assertThat(
            flow
                .draw("s1" to ScreenBody(listOf(label("a"))), "s2" to ScreenBody(listOf(label("a"))))
                .accepted()
                .content.bodies,
        ).hasSize(2)
    }

    @Test
    fun `배치 부품이 아닌 보이는 요소가 없으면 빈 본문으로 보고 거절한다`() {
        val empty = Finding(ScreenRule.EMPTY_BODY, listOf("s1"))

        assertThat(draw().rejected()).containsExactly(empty)
        assertThat(draw(box("outer", box("inner"))).rejected()).containsExactly(empty)
        assertThat(draw(box("outer", label("a", visible = false))).rejected()).containsExactly(empty)
        assertThat(draw(box("outer", label("a"))).accepted().content.bodies).hasSize(1)
    }

    private fun draw(vararg elements: Element): Verdict<Flow> = flow.draw("s1" to ScreenBody(elements.toList()))
}

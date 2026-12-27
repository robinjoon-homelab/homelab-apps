package xyz.robinjoon.flowbook.design.domain.flow

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.flow
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.IdRule
import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.LimitRule
import xyz.robinjoon.flowbook.design.domain.accepted
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.screen.Connection
import xyz.robinjoon.flowbook.design.domain.flow.screen.Edit
import xyz.robinjoon.flowbook.design.domain.flow.screen.Element
import xyz.robinjoon.flowbook.design.domain.flow.screen.ElementId
import xyz.robinjoon.flowbook.design.domain.flow.screen.PartUse
import xyz.robinjoon.flowbook.design.domain.flow.screen.Position
import xyz.robinjoon.flowbook.design.domain.flow.screen.ScreenBody
import xyz.robinjoon.flowbook.design.domain.flow.screen.ScreenRule
import xyz.robinjoon.flowbook.design.domain.flow.screen.StateBody
import xyz.robinjoon.flowbook.design.domain.rejected
import java.text.Normalizer

/** 상태의 다른 점을 이어서 고쳤을 때 저장한 목록이 아니라 화면에 보이는 결과로 확인한다. */
class StateChangesTest {
    private val drawn =
        designedFlow().draw("s1" to ScreenBody(listOf(label("title"), button("go", "s1-next")))).accepted()

    @Test
    fun `같은 요소를 여러 번 고친 상태에 새 값을 적으면 그 값이 보인다`() {
        val twice = state(text("title", "하나"), text("title", "둘"), back)

        assertThat(shown(twice.set("title", "셋"), "title")).isEqualTo("셋")
        // 앞의 편집에 합쳐 뒤로 옮기면 그 뒤에 고친 다른 값이 되돌아간다.
        val first = Edit.Change(ElementId("go"), mapOf("label" to InputValue.Text("하나"), "tone" to InputValue.Text("danger")))
        val toned = state(first, text("go", "둘"), back).change(listOf(set("go", InputValue.Text("plain"), "tone"))).accepted()
        assertThat(shown(toned, "go", "label")).isEqualTo("둘")
    }

    @Test
    fun `상태가 놓은 요소를 그 뒤에 다시 고쳤어도 새 값이 보인다`() {
        val renewed = Edit.Replace(ElementId("title"), listOf(label("title", text = "새로 놓음")))

        assertThat(shown(state(renewed, text("title", "고침"), back).set("title", "마지막"), "title")).isEqualTo("마지막")
        assertThat(shown(state(text("title", "고침"), renewed, back).set("title", "마지막"), "title")).isEqualTo("마지막")
    }

    @Test
    fun `상태에서 없앤 요소를 고치면 저장했다고 하지 않고 없다고 알린다`() {
        val removed = state(text("title", "고침"), Edit.Replace(ElementId("title"), listOf(label("other"))), back)

        assertThat(removed.change(listOf(set("title", InputValue.Text("셋")))).rejected())
            .containsExactly(Finding(IdRule.UNKNOWN_ID, listOf("s1-state", "title")))
    }

    @Test
    fun `상태에서 null을 적으면 화면의 입력값이 지워진다`() {
        val wide = button("go", "s1-next").let { it.copy(inputs = it.inputs + ("wide" to InputValue.Flag(true))) }
        val screen = drawn.draw("s1" to ScreenBody(listOf(label("title"), wide))).accepted()

        val cleared = screen.draw("s1-state" to StateBody(listOf(Edit.Change(ElementId("go"), mapOf("wide" to null)), back))).accepted()
        val merged =
            screen
                .draw("s1-state" to StateBody(listOf(back)))
                .accepted()
                .change(listOf(set("go", null, "wide")))
                .accepted()

        for (flow in listOf(cleared, merged)) {
            assertThat(element(flow, "s1-state", "go").inputs).containsOnlyKeys("label")
            assertThat(element(flow, "s1", "go").inputs).containsKey("wide")
        }
        assertThat(Flow.restore(FlowSnapshot(cleared.id, space, flowLabel, cleared.content, 5)).content).isEqualTo(cleared.content)
    }

    @Test
    fun `물려받은 요소를 여러 번 고쳐도 이동은 상태가 놓은 요소에서만 바꾼다`() {
        val placed = state(back, text("back", "뒤로"))
        val stay = Connection(reasonForNone = "준비 중")

        val moved = placed.change(listOf(FlowChange.SetElement(NodeId("s1-state"), ElementId("back"), connection = stay))).accepted()

        assertThat(element(moved, "s1-state", "back").connection).isEqualTo(stay)
        assertThat(shown(moved, "back", "label")).isEqualTo("뒤로")
    }

    @Test
    fun `편집을 겹쳐 쌓아도 적용하는 도중에 한도에서 멈춘다`() {
        val nested = (1..60).fold(box("leaf-0") as Element) { inner, depth -> box("box-0-$depth", inner) }
        val towers =
            (1..190).map { round ->
                val tower = (1..60).fold(box("leaf-$round") as Element) { inner, depth -> box("box-$round-$depth", inner) }
                Edit.Insert(ElementId("leaf-${round - 1}"), Position.Into("content"), listOf(tower))
            }

        val verdict = drawn.draw("s1-state" to StateBody(listOf(Edit.Insert(ElementId("title"), Position.After, listOf(nested))) + towers))

        assertThat(verdict.rejected()).containsExactly(Finding(ScreenRule.BODY_TOO_DEEP, listOf("s1-state"), listOf("64")))
    }

    @Test
    fun `같은 ID를 곱으로 늘리는 편집도 요소 한도에서 멈춘다`() {
        val doubling = List(40) { Edit.Insert(ElementId("title"), Position.After, listOf(label("title"))) }

        assertThat(drawn.draw("s1-state" to StateBody(doubling)).rejected())
            .contains(Finding(LimitRule.TOO_MANY_ELEMENTS, listOf("s1-state"), listOf("1000")))
    }

    @Test
    fun `화면과 똑같아 보이는 글자로는 다른 상태를 만들 수 없다`() {
        for (same in listOf("title ", " title", "ti\u200Btle", "title\uFEFF", "title\u3164", "title\uFE0F")) {
            val state = StateBody(listOf(text("title", same)))
            assertThat(drawn.draw("s1-state" to state).rejected())
                .containsExactly(Finding(ScreenRule.SAME_AS_SCREEN, listOf("s1-state"), listOf("s1")))
        }
        assertThat(drawn.draw("s1-state" to StateBody(listOf(text("title", "ti tle")))).accepted().version).isEqualTo(3)
        val spaced = drawn.draw("s1" to ScreenBody(listOf(label("title", text = "저장 한 글"), button("go", "s1-next")))).accepted()
        for (same in listOf("저장  한 글", "저장\n한\t글", "저장\u00A0한 글", Normalizer.normalize("저장 한 글", Normalizer.Form.NFD))) {
            assertThat(spaced.draw("s1-state" to StateBody(listOf(text("title", same)))).rejected())
                .containsExactly(Finding(ScreenRule.SAME_AS_SCREEN, listOf("s1-state"), listOf("s1")))
        }
    }

    @Test
    fun `화면을 고쳐 함께 달라 보이는 상태를 알려 준다`() {
        val complete = state(back)
        val added = Edit.Insert(ElementId("go"), Position.After, listOf(label("new")))

        val edited = complete.change(listOf(FlowChange.EditScreen(NodeId("s1"), added))).accepted()
        val covered = state(Edit.Hide(ElementId("title")), back)
        val hidden = covered.change(listOf(FlowChange.SetElement(NodeId("s1"), ElementId("title"), mapOf("text" to InputValue.Text("x")))))

        assertThat(edited.restyledSince(complete)).containsExactly(NodeId("s1-state"))
        assertThat(hidden.accepted().restyledSince(covered)).isEmpty()
        assertThat(edited.restyledSince(edited)).isEmpty()
    }

    private val back get() = Edit.Insert(ElementId("go"), Position.After, listOf(button("back", "s1-back")))

    private fun state(vararg edits: Edit): Flow = drawn.draw("s1-state" to StateBody(edits.toList())).accepted()

    private fun text(
        element: String,
        value: String,
    ) = Edit.Change(ElementId(element), mapOf((if (element == "title") "text" else "label") to InputValue.Text(value)))

    private fun set(
        element: String,
        value: InputValue?,
        input: String = "text",
    ) = FlowChange.SetElement(NodeId("s1-state"), ElementId(element), mapOf(input to value))

    private fun Flow.set(
        element: String,
        value: String,
    ): Flow = change(listOf(set(element, InputValue.Text(value)))).accepted()

    private fun element(
        flow: Flow,
        node: String,
        element: String,
    ): PartUse =
        flow
            .drawn(NodeId(node))
            ?.placed()
            .orEmpty()
            .filterIsInstance<PartUse>()
            .single { it.id.value == element }

    private fun shown(
        flow: Flow,
        element: String,
        input: String = "text",
    ): String = (element(flow, "s1-state", element).inputs.getValue(input) as InputValue.Text).value
}

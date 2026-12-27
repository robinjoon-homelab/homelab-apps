package xyz.robinjoon.flowbook.design.domain.flow.screen

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.Input
import xyz.robinjoon.flowbook.design.domain.InputType
import xyz.robinjoon.flowbook.design.domain.InputValue
import xyz.robinjoon.flowbook.design.domain.PartId
import xyz.robinjoon.flowbook.design.domain.PartSpec
import xyz.robinjoon.flowbook.design.domain.Role
import xyz.robinjoon.flowbook.design.domain.accepted
import xyz.robinjoon.flowbook.design.domain.flow.FlowChange
import xyz.robinjoon.flowbook.design.domain.flow.Stage
import xyz.robinjoon.flowbook.design.domain.flow.StageRule
import xyz.robinjoon.flowbook.design.domain.flow.box
import xyz.robinjoon.flowbook.design.domain.flow.button
import xyz.robinjoon.flowbook.design.domain.flow.catalog
import xyz.robinjoon.flowbook.design.domain.flow.designedFlow
import xyz.robinjoon.flowbook.design.domain.flow.draw
import xyz.robinjoon.flowbook.design.domain.flow.exemption
import xyz.robinjoon.flowbook.design.domain.flow.go
import xyz.robinjoon.flowbook.design.domain.flow.graph.GapRule
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeKind
import xyz.robinjoon.flowbook.design.domain.flow.graph.StateKind
import xyz.robinjoon.flowbook.design.domain.flow.graph.TransitionId
import xyz.robinjoon.flowbook.design.domain.flow.label
import xyz.robinjoon.flowbook.design.domain.flow.labels
import xyz.robinjoon.flowbook.design.domain.flow.node
import xyz.robinjoon.flowbook.design.domain.rejected

class VisibleContentTest {
    private val flow = designedFlow()
    private val title = ElementId("title")
    private val screen = "s1" to ScreenBody(listOf(label("title"), button("go", "s1-next")))
    private val emptyCard = PartUse(ElementId("card"), PartId("card"))

    @ParameterizedTest(name = "{0}")
    @MethodSource("invisibleDifferences")
    fun `보이지 않는 차이만 있는 상태는 화면과 같다고 본다`(
        name: String,
        edit: Edit,
    ) {
        assertThat(flow.draw(screen, "s1-state" to StateBody(listOf(edit))).rejected())
            .describedAs(name)
            .containsExactly(Finding(ScreenRule.SAME_AS_SCREEN, listOf("s1-state"), listOf("s1")))
    }

    @Test
    fun `글자나 순서나 반복이 달라지면 다른 모습이다`() {
        val edits =
            listOf(
                Edit.ChangeInputs(title, mapOf("text" to InputValue.Text("새 제목"))),
                Edit.Replace(title, listOf(label("title").copy(display = Display(repeated = true)))),
                Edit.ChangeInputs(ElementId("go"), mapOf("tone" to InputValue.Text("danger"))),
                Edit.Insert(ElementId("go"), Position.After, listOf(label("more"))),
            )

        for (edit in edits) assertThat(flow.draw(screen, "s1-state" to StateBody(listOf(edit))).accepted().warnings).isEmpty()
    }

    @Test
    fun `보이지 않는 요소에 연결한 이동은 연결된 것으로 보지 않는다`() {
        val missing = Finding(StageRule.TRANSITION_NOT_CONNECTED, listOf("s1", "s1-next"))
        val hiddenChild = box("wrap", button("go", "s1-next").withVisible(false))

        for (carrier in listOf(box("wrap"), hiddenChild, label("wrap", text = ""), emptyCard)) {
            val linked = carrier.copy(connection = Connection(listOf(TransitionId("s1-next"))))
            assertThat(flow.draw("s1" to ScreenBody(listOf(label("title"), linked))).accepted().remaining).contains(missing)
        }
        val shown = box("wrap", label("text")).copy(connection = Connection(listOf(TransitionId("s1-next"))))
        assertThat(flow.draw("s1" to ScreenBody(listOf(shown))).accepted().remaining).doesNotContain(missing)
    }

    @Test
    fun `빈 부품으로는 예외 비율을 낮출 수 없다`() {
        val fillers =
            listOf(
                labels(9).map { it.copy(inputs = mapOf("text" to InputValue.Text(" "))) },
                labels(9).map { it.copy(inputs = emptyMap()) },
                (1..9).map { emptyCard.copy(id = ElementId("card-$it")) },
            )

        for (filler in fillers) {
            assertThat(flow.draw("s1" to ScreenBody(filler + exemption("sign"))).rejected())
                .containsExactly(Finding(ScreenRule.EXEMPTION_RATIO_EXCEEDED, listOf("s1"), listOf("1", "1")))
        }
    }

    @Test
    fun `빈 부품만 있는 화면은 빈 본문이다`() {
        for (blank in listOf(label("t", text = ""), emptyCard, box("wrap", emptyCard))) {
            assertThat(
                flow.draw("s1" to ScreenBody(listOf(blank))).rejected(),
            ).containsExactly(Finding(ScreenRule.EMPTY_BODY, listOf("s1")))
        }
    }

    @Test
    fun `채울 것이 없거나 기본값이 있는 부품은 놓기만 해도 보인다`() {
        val divider = PartSpec(PartId("divider"), Role.BODY)
        val spinner = PartSpec(PartId("spinner"), Role.ALERT, listOf(Input("size", InputType.Choice(listOf("small", "large")))))
        val hint = PartSpec(PartId("hint"), Role.BODY, listOf(Input("text", InputType.Text, default = InputValue.Text("도움말"))))
        val wider = catalog.copy(version = 2, parts = catalog.parts + divider + spinner + hint)
        val flow = flow.change(listOf(FlowChange.UseKit(wider))).accepted()

        for (part in listOf(divider, spinner, hint)) {
            val body = ScreenBody(listOf(PartUse(ElementId("only"), part.id)))
            assertThat(flow.draw("s1" to body).accepted().seen(NodeId("s1"))).hasSize(1)
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["", " ", "\n\t", "\u200B", "\u3164", "\u2800\uFEFF", "\u00AD\u2060", "\uDB40\uDC41"])
    fun `필수 글자에 보이지 않는 문자만 적으면 빠진 값으로 본다`(text: String) {
        val blank = button("go", "s1-next").copy(inputs = mapOf("label" to InputValue.Text(text)))

        assertThat(flow.draw("s1" to ScreenBody(listOf(label("title"), blank))).rejected())
            .containsExactly(Finding(ScreenRule.INPUT_MISSING, listOf("s1", "go", "label"), listOf("TEXT")))
    }

    @ParameterizedTest
    @ValueSource(strings = ["가", "0", "…", "😀", "é"])
    fun `보이는 글자가 하나라도 있으면 채운 값이다`(text: String) {
        val filled = button("go", "s1-next").copy(inputs = mapOf("label" to InputValue.Text(text)))

        assertThat(flow.draw("s1" to ScreenBody(listOf(filled))).accepted().seen(NodeId("s1"))).containsExactly(filled)
    }

    @Test
    fun `누를 수 있는 이동이 하나도 보이지 않는 상태는 이유를 적어야 완성된다`() {
        val state = NodeKind.State(NodeId("s1"), StateKind.FAILED)
        val hidden = "s1-state" to StateBody(listOf(Edit.Hide(ElementId("go"))))
        val kept = "s1-state" to StateBody(listOf(Edit.Insert(title, Position.After, listOf(label("note")))))
        val stuck = Finding(GapRule.USER_ACTION_MISSING, listOf("s1-state"))

        fun failing(vararg reasons: String) = node("s1-state", state).copy(skips = reasons.associateBy { GapRule.USER_ACTION_MISSING })
        val quiet = flow.change(listOf(FlowChange.PutNode(failing()))).accepted()

        assertThat(quiet.draw(screen, hidden).accepted().remaining).containsExactly(stuck)
        assertThat(quiet.draw(screen, kept).accepted().stage).isEqualTo(Stage.COMPLETE)
        val excused = quiet.change(listOf(FlowChange.PutNode(failing("3초 뒤에 앱이 닫힌다")))).accepted()
        assertThat(excused.draw(screen, hidden).accepted().stage).isEqualTo(Stage.COMPLETE)
    }

    @Test
    fun `기다리는 상태에는 누를 수 있는 이동이 없어도 된다`() {
        val waiting = node("s1-state", NodeKind.State(NodeId("s1"), StateKind.LOADING), go("s1-back", "s1"))
        val flow = flow.change(listOf(FlowChange.PutNode(waiting))).accepted()

        assertThat(
            flow.draw(screen, "s1-state" to StateBody(listOf(Edit.Hide(ElementId("go"))))).accepted().stage,
        ).isEqualTo(Stage.COMPLETE)
    }

    companion object {
        private fun after(element: Element) = Edit.Insert(ElementId("title"), Position.After, listOf(element))

        private fun swap(element: Element) = Edit.Replace(ElementId("title"), listOf(element))

        @JvmStatic
        fun invisibleDifferences(): List<Array<Any>> =
            listOf(
                arrayOf("빈 배치 부품", after(box("blank"))),
                arrayOf("글자가 빈 부품", after(label("blank", text = ""))),
                arrayOf("기본값을 그대로 적음", Edit.ChangeInputs(ElementId("go"), mapOf("tone" to InputValue.Text("plain")))),
                arrayOf("꺼진 표시를 적음", Edit.ChangeInputs(ElementId("go"), mapOf("wide" to InputValue.Flag(false)))),
                arrayOf("요소 ID만 바꿈", swap(label("title-2", text = "title"))),
                arrayOf("이동이 없는 이유만 더함", swap(label("title").copy(connection = Connection(reasonForNone = "x")))),
                arrayOf("이동만 바꿈", Edit.Replace(ElementId("go"), listOf(button("go", "s1-back")))),
                arrayOf("배치 부품으로 감쌈", swap(box("wrap", label("title")))),
            )
    }
}

package xyz.robinjoon.flowbook.design.domain.flow.screen

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.PartId
import xyz.robinjoon.flowbook.design.domain.Verdict
import xyz.robinjoon.flowbook.design.domain.accepted
import xyz.robinjoon.flowbook.design.domain.flow.Flow
import xyz.robinjoon.flowbook.design.domain.flow.box
import xyz.robinjoon.flowbook.design.domain.flow.designedFlow
import xyz.robinjoon.flowbook.design.domain.flow.draw
import xyz.robinjoon.flowbook.design.domain.flow.exemption
import xyz.robinjoon.flowbook.design.domain.flow.label
import xyz.robinjoon.flowbook.design.domain.flow.labels
import xyz.robinjoon.flowbook.design.domain.rejected
import xyz.robinjoon.flowbook.design.domain.warned

class ExemptionTest {
    private val flow = designedFlow(screens = 3)
    private val wave = Piece(PieceKind.VECTOR, "M0 0L9 9")
    private val dot = Piece(PieceKind.SHAPE, "circle")

    @Test
    fun `예외에는 이유와 먼저 검토한 부품과 조각이 있어야 한다`() {
        val bare = Exemption(ElementId("sign"), " ", emptyList(), emptyList())

        assertThat(draw(labels(9) + bare).rejected())
            .containsExactly(
                Finding(ScreenRule.EXEMPTION_REASON_MISSING, listOf("s1", "sign")),
                Finding(ScreenRule.EXEMPTION_REVIEW_MISSING, listOf("s1", "sign")),
                Finding(ScreenRule.EXEMPTION_EMPTY, listOf("s1", "sign")),
            )
        assertThat(draw(labels(9) + exemption("sign")).warned()).isEmpty()
    }

    @Test
    fun `먼저 검토했다고 적은 부품은 목록에 있어야 한다`() {
        val sign = exemption("sign").copy(reviewed = listOf(PartId("label"), PartId("ghost")))

        assertThat(draw(labels(9) + sign).rejected())
            .containsExactly(Finding(ScreenRule.UNKNOWN_PART, listOf("s1", "sign"), listOf("ghost")))
    }

    @ParameterizedTest(name = "부품 {0}개와 예외 조각 {1}개는 통과 {2}")
    @CsvSource("8, 1, false", "9, 1, true", "17, 2, false", "18, 2, true", "0, 1, false")
    fun `예외 조각은 열에 하나까지 허용한다`(
        parts: Int,
        pieces: Int,
        allowed: Boolean,
    ) {
        val separate = (1..pieces).map { exemption("sign-$it") }
        val together = exemption("sign", *Array(pieces) { wave })

        for (elements in listOf(separate, listOf(together))) {
            val verdict = draw(labels(parts) + elements)
            if (allowed) {
                assertThat(verdict.warned()).isEmpty()
            } else {
                assertThat(verdict.rejected()).containsExactly(
                    ratio(
                        "s1",
                        pieces,
                        parts + pieces,
                    ),
                )
            }
        }
    }

    @Test
    fun `배치 부품을 겹겹이 넣어도 비율은 그대로다`() {
        val nested = labels(8).foldIndexed(box("box-0")) { depth, inner, part -> box("box-${depth + 1}", inner, part) }
        val padded = (1..50).fold(nested) { inner, depth -> box("pad-$depth", inner) }

        assertThat(draw(listOf(padded, exemption("sign"))).rejected()).containsExactly(ratio("s1", 1, 9))
        assertThat(draw(listOf(box("outer", padded, label("ninth")), exemption("sign"))).warned()).isEmpty()
    }

    @Test
    fun `배치 부품 안에 넣은 예외도 센다`() {
        assertThat(draw(listOf(box("outer", box("inner", exemption("sign")), *labels(8).toTypedArray()))).rejected())
            .containsExactly(ratio("s1", 1, 9))
    }

    @Test
    fun `숨긴 부품으로는 개수를 늘릴 수 없고 숨긴 예외도 세지 않는다`() {
        val hiddenBox = box("hidden", *labels(20).toTypedArray()).withVisible(false)
        val shown = (1..8).map { label("shown-$it") }

        assertThat(draw(shown + label("ninth", visible = false) + exemption("sign")).rejected()).containsExactly(ratio("s1", 1, 9))
        assertThat(draw(shown + hiddenBox + exemption("sign")).rejected()).containsExactly(ratio("s1", 1, 9))
        assertThat(draw(shown + exemption("sign").withVisible(false)).warned()).isEmpty()
    }

    @Test
    fun `반복 요소는 자식까지 한 번만 센다`() {
        val row = box("row", label("eighth")).copy(display = Display(repeated = true))
        val repeated = labels(7).map { it.copy(display = Display(repeated = true)) }

        assertThat(draw(repeated + row + exemption("sign")).rejected()).containsExactly(ratio("s1", 1, 9))
    }

    @Test
    fun `상태에서만 예외를 늘려도 상태마다 따로 검사한다`() {
        val screen = "s1" to ScreenBody(labels(9) + exemption("sign"))
        val more = Edit.Insert(ElementId("sign"), Position.After, listOf(exemption("extra", dot)))
        val padded = listOf(more) + (1..9).map { Edit.Insert(ElementId("sign"), Position.After, listOf(label("more-$it"))) }

        assertThat(flow.draw(screen, "s1-state" to StateBody(listOf(more))).rejected()).containsExactly(ratio("s1-state", 2, 11))
        assertThat(flow.draw(screen, "s1-state" to StateBody(padded)).warned()).isEmpty()
    }

    @Test
    fun `상태에서 부품을 숨겨 비율이 넘으면 거절한다`() {
        val hide = StateBody(listOf(Edit.Hide(ElementId("label-1"))))

        assertThat(flow.draw("s1" to ScreenBody(labels(9) + exemption("sign")), "s1-state" to hide).rejected())
            .containsExactly(ratio("s1-state", 1, 9))
    }

    @Test
    fun `같은 모양의 예외는 두 번째 화면에서 경고하고 세 번째 화면부터 거절한다`() {
        val body = ScreenBody(labels(9) + exemption("sign"))

        assertThat(flow.draw("s1" to body).warned()).isEmpty()
        val twice = flow.draw("s1" to body, "s2" to body)
        assertThat(twice.warned()).containsExactly(Finding(ScreenRule.EXEMPTION_REPEATED, listOf("s2", "sign"), listOf("s1", "s2")))
        assertThat(twice.accepted().draw("s3" to body).rejected())
            .containsExactly(Finding(ScreenRule.EXEMPTION_REPEATED, listOf("s3", "sign"), listOf("s1", "s2", "s3")))
    }

    @Test
    fun `문구와 이미지와 조각 순서만 바꾼 복사도 같은 모양으로 본다`() {
        fun copy(
            screen: Int,
            pieces: List<Piece>,
        ) = "s$screen" to ScreenBody(labels(27) + exemption("sign-$screen", *pieces.toTypedArray()).copy(reason = "이유 $screen"))
        val photo = Piece(PieceKind.IMAGE, "a.png")
        val name = Piece(PieceKind.TEXT, "김")

        val copies =
            arrayOf(
                copy(1, listOf(wave, photo, name)),
                copy(2, listOf(name.copy(content = "이"), wave, photo)),
                copy(3, listOf(photo.copy(content = "b.png"), wave, name)),
            )

        assertThat(flow.draw(*copies).rejected().map { it.rule }).containsExactly(ScreenRule.EXEMPTION_REPEATED)
    }

    @Test
    fun `좌표를 적는 방식만 바꾼 벡터는 같은 모양으로 본다`() {
        val bodies =
            listOf("M0 0L9 9", " M0,0 L9,9 ", "M 0 0\n L 9 9").mapIndexed { index, path ->
                "s${index + 1}" to ScreenBody(labels(9) + exemption("sign", Piece(PieceKind.VECTOR, path)))
            }

        assertThat(flow.draw(*bodies.toTypedArray()).rejected())
            .containsExactly(Finding(ScreenRule.EXEMPTION_REPEATED, listOf("s3", "sign"), listOf("s1", "s2", "s3")))
    }

    @Test
    fun `조각을 나누거나 글자를 덧붙여도 되풀이한 조각을 찾는다`() {
        val together = "s1" to ScreenBody(labels(27) + exemption("a", wave, dot))
        val apart = "s2" to ScreenBody(labels(27) + exemption("a", wave) + exemption("b", dot))
        val captioned = "s3" to ScreenBody(labels(27) + exemption("a", wave, Piece(PieceKind.TEXT, "설명")))

        assertThat(flow.draw(together, apart, captioned).rejected())
            .containsExactly(Finding(ScreenRule.EXEMPTION_REPEATED, listOf("s3", "a"), listOf("s1", "s2", "s3")))
        assertThat(flow.draw(together, apart).warned().map { it.target }).containsExactly(listOf("s2", "a"), listOf("s2", "b"))
    }

    @Test
    fun `글자만 있는 예외는 글자 수가 다르면 다른 모양이다`() {
        val caption = Piece(PieceKind.TEXT, "설명")
        val bodies = (1..3).map { "s$it" to ScreenBody(labels(27) + exemption("sign", *Array(it) { caption })) }

        assertThat(flow.draw(*bodies.toTypedArray()).warned()).isEmpty()
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            "VECTOR | M0 0L9 9",
            "VECTOR | m.5-1h3v4z M 0,0 C1 1 2 2 3 3 4 4 5 5 6 6",
            "VECTOR | M0 0a1 1 0 0110 10",
            "ICON   | M4 12l5 5L20 6",
            "SHAPE  | circle",
            "SHAPE  | circle 40",
            "SHAPE  | ellipse 60 40",
            "SHAPE  | rect 60 40 8",
            "SHAPE  | line 60.5",
            "BOX    | 240",
            "BOX    | 240 80 8",
            "TEXT   | <아무 글자>",
        ],
    )
    fun `웹이 그릴 수 있는 조각의 값을 받는다`(
        kind: PieceKind,
        content: String,
    ) {
        assertThat(draw(labels(9) + exemption("sign", Piece(kind, content))).warned()).isEmpty()
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = [
            "VECTOR | L9 9",
            "VECTOR | M0",
            "VECTOR | M0 0L9",
            "VECTOR | M0 0a1 1 0 2 1 10 10",
            "VECTOR | M0 0;x",
            "VECTOR | M",
            "ICON   | trash",
            "SHAPE  | star 40",
            "SHAPE  | circle 40 40",
            "SHAPE  | rect 60 -40",
            "BOX    | wide",
            "BOX    | 1 2 3 4",
        ],
    )
    fun `그릴 수 없는 조각의 값은 거절한다`(
        kind: PieceKind,
        content: String,
    ) {
        assertThat(draw(labels(9) + exemption("sign", Piece(kind, content))).rejected())
            .containsExactly(Finding(ScreenRule.PIECE_INVALID, listOf("s1", "sign"), listOf(kind.name, content)))
    }

    @Test
    fun `내용이 빈 조각은 조각이 없는 것과 같다`() {
        assertThat(draw(labels(9) + exemption("sign", Piece(PieceKind.BOX, " "))).rejected())
            .containsExactly(Finding(ScreenRule.EXEMPTION_EMPTY, listOf("s1", "sign")))
    }

    @Test
    fun `모양이 다른 예외는 화면이 늘어도 따로 센다`() {
        val bodies = (1..3).map { "s$it" to ScreenBody(labels(9) + exemption("sign", Piece(PieceKind.VECTOR, "M$it 0L9 9"))) }

        assertThat(flow.draw(*bodies.toTypedArray()).warned()).isEmpty()
    }

    @Test
    fun `상태에 나온 예외는 주인 화면에 나온 것으로 센다`() {
        val plain = ScreenBody(labels(9))
        val sign = StateBody(listOf(Edit.Insert(ElementId("label-1"), Position.After, listOf(exemption("sign")))))
        val two =
            arrayOf(
                "s1" to ScreenBody(labels(9) + exemption("sign")),
                "s1-state" to StateBody(listOf(Edit.Change(ElementId("label-1"), label("x").inputs))),
            )

        assertThat(flow.draw(*two).warned()).isEmpty()
        assertThat(
            flow.draw(*two, "s2" to plain, "s2-state" to sign).warned().map { it.target },
        ).containsExactly(listOf("s2-state", "sign"))
        assertThat(flow.draw(*two, "s2" to plain, "s2-state" to sign, "s3" to plain, "s3-state" to sign).rejected())
            .containsExactly(Finding(ScreenRule.EXEMPTION_REPEATED, listOf("s3-state", "sign"), listOf("s1", "s2", "s3")))
    }

    private fun draw(elements: List<Element>): Verdict<Flow> = flow.draw("s1" to ScreenBody(elements))

    private fun ratio(
        node: String,
        pieces: Int,
        total: Int,
    ) = Finding(ScreenRule.EXEMPTION_RATIO_EXCEEDED, listOf(node), listOf("$pieces", "$total"))
}

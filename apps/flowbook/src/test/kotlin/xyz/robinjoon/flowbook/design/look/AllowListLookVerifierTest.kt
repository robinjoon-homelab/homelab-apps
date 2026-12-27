package xyz.robinjoon.flowbook.design.look

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import xyz.robinjoon.flowbook.design.adapter.outbound.look.AllowListLookVerifier
import xyz.robinjoon.flowbook.design.adapter.outbound.look.AllowedLook
import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.Input
import xyz.robinjoon.flowbook.design.domain.InputType
import xyz.robinjoon.flowbook.design.domain.PartId
import xyz.robinjoon.flowbook.design.domain.PartSpec
import xyz.robinjoon.flowbook.design.domain.PartState
import xyz.robinjoon.flowbook.design.domain.Role
import xyz.robinjoon.flowbook.design.domain.Slot
import xyz.robinjoon.flowbook.design.domain.kit.KitDesign
import xyz.robinjoon.flowbook.design.domain.kit.KitRule
import xyz.robinjoon.flowbook.design.domain.kit.LookRule
import xyz.robinjoon.flowbook.design.domain.kit.Part
import xyz.robinjoon.flowbook.design.domain.kit.PartLook
import xyz.robinjoon.flowbook.design.domain.kit.Token
import xyz.robinjoon.flowbook.design.domain.kit.TokenKind
import xyz.robinjoon.flowbook.design.domain.kit.Usage
import java.io.File

/** 웹 테스트도 같은 `look/cases.json`을 읽는다. 사례를 바꾸면 양쪽 판정이 함께 바뀌어야 한다. */
class AllowListLookVerifierTest {
    private val cases = JsonMapper.shared().readTree(File("look/cases.json"))
    private val verifier = AllowListLookVerifier()
    private val tokens = cases.path("tokens").texts().map { Token(it, kindOf(it), valueOf(kindOf(it)), "시험") }
    private val spec =
        PartSpec(
            PartId("part"),
            Role.GROUP,
            cases.at("/part/inputs").values().map(::input),
            cases.at("/part/slots").texts().map { Slot(it, setOf(Role.MEDIA)) },
        )

    @TestFactory
    fun `HTML 사례`(): List<DynamicTest> = looks("html") { PartLook(it, "") }

    @TestFactory
    fun `CSS 사례`(): List<DynamicTest> = looks("css") { PartLook(HTML, it) }

    @TestFactory
    fun `토큰 값 사례`(): List<DynamicTest> =
        cases.path("tokenValues").properties().flatMap { (kind, values) ->
            fun verified(value: String) = verifier.verify(KitDesign(listOf(Token("t", TokenKind.valueOf(kind), value, "시험"))))
            values.path("pass").texts().map { dynamicTest("$kind 받음: $it") { assertThat(verified(it)).isEmpty() } } +
                values.path("refuse").texts().map {
                    dynamicTest("$kind 거절: $it") {
                        assertThat(verified(it)).containsExactly(Finding(LookRule.TOKEN_VALUE_INVALID, listOf("t"), listOf(kind)))
                    }
                }
        }

    @TestFactory
    fun `호스트 속성이 되는 입력값 이름`(): List<DynamicTest> {
        fun verified(
            name: String,
            type: InputType,
        ) = verifier.verify(KitDesign(parts = listOf(part(PartSpec(PartId("p"), Role.BODY, listOf(Input(name, type))), null))))
        return cases.at("/hostInputs/pass").texts().map { dynamicTest("받음: $it") { assertThat(verified(it, InputType.Flag)).isEmpty() } } +
            cases.at("/hostInputs/refuse").texts().map { name ->
                dynamicTest("거절: $name") {
                    val refused = Finding(KitRule.RESERVED_NAME, listOf("p", name))
                    assertThat(verified(name, InputType.Flag)).containsExactly(refused)
                    assertThat(verified(name, InputType.Choice(listOf("x")))).containsExactly(refused)
                    assertThat(verified(name, InputType.Text)).isEmpty()
                }
            }
    }

    @Test
    fun `서버가 모르는 규칙이 허용 목록에 생기면 시작하지 않는다`() {
        val source = File("look/allowed.json").readText()
        val mapper = JsonMapper.shared()

        assertThatCode { AllowedLook(mapper.readTree(source)) }.doesNotThrowAnyException()
        for (known in listOf("\"maxBytes\": {", "\"attributes\": {", "\"selectors\": {", "\"css\": {", "\"properties\": {")) {
            check(known in source)
            assertThatThrownBy { AllowedLook(mapper.readTree(source.replaceFirst(known, "$known \"refusedLater\": [],"))) }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessageContaining("refusedLater")
        }
    }

    @Test
    fun `모양에 드러나지 않는 입력값과 상태를 찾는다`() {
        val states = setOf(PartState.DEFAULT, PartState.BUSY, PartState.SELECTED)
        val shown =
            """<div><img src="{{photo}}"><p title="{{label}}" data-when="variant=primary"></p><slot name="icon"></slot></div>""" to
                """:host([wide]) { width: 100% } :host([state="busy"]), .x { opacity: .5 } :host([state='selected']) p { color: inherit }"""
        val hidden =
            """<div><slot name="icon"></slot></div>""" to
                // 선언이 없는 규칙, 호스트가 아닌 선택자, 글자 입력값의 호스트 속성은 아무것도 드러내지 않는다.
                """:host([wide]) {} [variant] { width: 1px } :host([label]) { width: 1px } :host([state="error"]) { width: 1px } .busy { width: 1px }"""

        fun unseen(look: Pair<String, String>) =
            verifier.unseen(KitDesign(tokens, listOf(part(spec.copy(states = states), PartLook(look.first, look.second)))))

        assertThat(unseen(shown)).isEmpty()
        assertThat(unseen(hidden)).containsExactly(
            Finding(LookRule.LOOK_INPUT_UNSEEN, listOf("part", "label")),
            Finding(LookRule.LOOK_INPUT_UNSEEN, listOf("part", "variant")),
            Finding(LookRule.LOOK_INPUT_UNSEEN, listOf("part", "wide")),
            Finding(LookRule.LOOK_INPUT_UNSEEN, listOf("part", "photo")),
            Finding(LookRule.LOOK_STATE_UNSEEN, listOf("part"), listOf("BUSY", "SELECTED")),
        )
    }

    @Test
    fun `틀린 곳의 줄과 칸과 값을 알려 준다`() {
        val html = "<div>\n  <slot name=\"icon\"></slot>\n  <span onclick=\"x\">{{ghost}}</span>\n</div>"
        val css = ".a { color: inherit }\n.b {\n  color: red;\n}"

        assertThat(verify(PartLook(html, css)))
            .containsExactly(
                Finding(LookRule.ATTRIBUTE_NOT_ALLOWED, listOf("part", "html"), listOf("3", "9", "onclick")),
                Finding(LookRule.LOOK_INPUT_UNKNOWN, listOf("part", "html"), listOf("3", "21", "ghost")),
                Finding(LookRule.VALUE_NOT_ALLOWED, listOf("part", "css"), listOf("3", "3", "red")),
            )
    }

    @Test
    fun `HTML과 CSS는 각각 8KB까지 받는다`() {
        fun html(length: Int) = "<div><slot name=\"icon\"></slot>${"a".repeat(length - 36)}</div>"

        fun css(length: Int) = "/*${"a".repeat(length - 4)}*/"

        assertThat(verify(PartLook(html(8192), css(8192)))).isEmpty()
        assertThat(verify(PartLook(html(8193), css(8193))))
            .containsExactly(
                Finding(LookRule.LOOK_TOO_LONG, listOf("part", "html"), listOf("8192")),
                Finding(LookRule.LOOK_TOO_LONG, listOf("part", "css"), listOf("8192")),
            )
    }

    private fun looks(
        source: String,
        look: (String) -> PartLook,
    ): List<DynamicTest> =
        cases.at("/$source/pass").texts().map { dynamicTest("받음: $it") { assertThat(verify(look(it))).isEmpty() } } +
            cases.at("/$source/refuse").values().map { case ->
                val value = case.path("value").stringValue()
                dynamicTest("거절: $value") {
                    assertThat(verify(look(value)).map { it.rule.name }.distinct()).containsExactly(case.path("rule").stringValue())
                }
            }

    private fun verify(look: PartLook) = verifier.verify(KitDesign(tokens, listOf(part(spec, look))))

    private fun part(
        spec: PartSpec,
        look: PartLook?,
    ) = Part(spec, "시험", Usage("쓴다", "안 쓴다"), look)

    private fun input(json: JsonNode): Input {
        val type =
            when (json.path("type").stringValue()) {
                "CHOICE" -> InputType.Choice(json.path("options").texts())
                "FLAG" -> InputType.Flag
                "IMAGE" -> InputType.Image
                else -> InputType.Text
            }
        return Input(json.path("name").stringValue(), type)
    }

    private fun kindOf(name: String) =
        when (name) {
            "title", "body" -> TokenKind.TEXT
            "shadow" -> TokenKind.SHADOW
            "gap" -> TokenKind.SPACE
            "round" -> TokenKind.RADIUS
            else -> TokenKind.COLOR
        }

    private fun valueOf(kind: TokenKind) =
        when (kind) {
            TokenKind.TEXT -> "16px/24px system-ui"
            TokenKind.SHADOW -> "none"
            TokenKind.SPACE, TokenKind.RADIUS -> "8px"
            else -> "#000"
        }

    private fun JsonNode.texts(): List<String> = values().map { it.stringValue() }

    private companion object {
        const val HTML = "<div><slot name=\"icon\"></slot></div>"
    }
}

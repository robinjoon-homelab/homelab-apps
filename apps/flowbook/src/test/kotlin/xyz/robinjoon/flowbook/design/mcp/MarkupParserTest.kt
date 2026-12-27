package xyz.robinjoon.flowbook.design.mcp

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.catchThrowable
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.MarkupException
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.MarkupParser
import xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp.toText
import xyz.robinjoon.flowbook.design.application.model.Markup
import xyz.robinjoon.flowbook.design.application.model.MarkupRule

class MarkupParserTest {
    @Test
    fun `태그와 속성과 글자와 값 없는 표시를 읽는다`() {
        val parsed =
            MarkupParser.parse(
                """
                <!-- 설명은 버린다 -->
                <stack gap = 'wide'>
                  <title>메모 &amp; 할 일 &lt;1&#50;&#xB9AC;&gt;</title>
                  <button hidden el="a" go="x y"/>
                </stack>
                <divider/>
                """,
            )

        assertThat(parsed).containsExactly(
            Markup(
                "stack",
                mapOf("gap" to "wide"),
                listOf(Markup("title", text = "메모 & 할 일 <12리>"), Markup("button", mapOf("hidden" to null, "el" to "a", "go" to "x y"))),
            ),
            Markup("divider"),
        )
    }

    @Test
    fun `글로 적었다가 다시 읽어도 같다`() {
        val markup =
            listOf(
                Markup("label", mapOf("text" to "\"따옴표\" & <꺾쇠>\n다음 줄", "wide" to null), text = "a < b && c > d"),
                Markup("stack", children = listOf(Markup("slot", mapOf("name" to "x"), listOf(Markup("label", text = "안"))))),
            )

        assertThat(MarkupParser.parse(markup.toText())).isEqualTo(markup)
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "<a",
            "<a b=c/>",
            "<a b=\"1\" b=\"2\"/>",
            "<a b=\"1\"c=\"2\"/>",
            "<a b=\"<c/>\"/>",
            "<a b=\"1/>",
            "<a></b>",
            "</a>",
            "<a/>글자",
            "<a>&nbsp;</a>",
            "<a>R&D</a>",
            "<a>&#xD800;</a>",
            "<a>&#0;</a>",
            "<![CDATA[x]]>",
            "<!DOCTYPE a [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><a>&x;</a>",
            "<?php echo 1 ?>",
            "<!-- 끝나지 않는 설명",
        ],
    )
    fun `알 수 없는 글은 거절한다`(source: String) {
        assertThat(failure(source).rule).isEqualTo(MarkupRule.MARKUP_BROKEN)
    }

    @Test
    fun `틀린 줄과 칸을 알려 준다`() {
        val failure = failure("<stack>\n  <title>가</title>\n  <title>나</label>\n</stack>")

        assertThat(listOf(failure.line, failure.column)).containsExactly(3, 11)
    }

    @Test
    fun `길이와 깊이에 한도가 있고 자리를 나누는 태그는 깊이에 넣지 않는다`() {
        fun nested(
            depth: Int,
            inner: String = "",
        ) = "<a>".repeat(depth) + inner + "</a>".repeat(depth)

        assertThat(MarkupParser.parse(nested(64))).hasSize(1)
        assertThat(MarkupParser.parse(nested(63, "<slot name=\"x\"><a/></slot>"))).hasSize(1)
        assertThat(failure(nested(65)).rule).isEqualTo(MarkupRule.MARKUP_TOO_DEEP)
        assertThat(failure("<slot>".repeat(100_000 / 6)).rule).isEqualTo(MarkupRule.MARKUP_TOO_DEEP)
        assertThat(MarkupParser.parse("<a>" + "가".repeat(99_993) + "</a>")).hasSize(1)
        assertThat(failure("<a>" + "가".repeat(99_994) + "</a>").rule).isEqualTo(MarkupRule.MARKUP_TOO_LONG)
    }

    private fun failure(source: String): MarkupException {
        val thrown = catchThrowable { MarkupParser.parse(source) }
        assertThat(thrown).describedAs(source.take(80)).isInstanceOf(MarkupException::class.java)
        return thrown as? MarkupException ?: error("거절되지 않음")
    }
}

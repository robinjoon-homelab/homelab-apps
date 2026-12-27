package xyz.robinjoon.mailbox

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import xyz.robinjoon.mailbox.delivery.application.model.LinkedText

class LinkedTextTest {
    private fun check(
        source: String,
        slack: String,
        markdown: String,
    ) {
        assertEquals(slack, LinkedText(source).slack())
        assertEquals(markdown, LinkedText(source).markdown())
    }

    @Test
    fun `링크 표기에 상관없이 주소와 이름을 각 형식으로 유지한다`() {
        check("https://a.test/?x=1&y=2 끝", "https://a.test/?x=1&amp;y=2 끝", "https://a.test/?x=1&y=2 끝")
        check("<https://a.test/1>입니다", "<https://a.test/1|https://a.test/1>입니다", "[https://a.test/1](https://a.test/1)입니다")
        check("<https://a.test/1|G&마켓>", "<https://a.test/1|G&amp;마켓>", "[G&amp;마켓](https://a.test/1)")
        check("[G마켓](http://a.test/1)", "<http://a.test/1|G마켓>", "[G마켓](http://a.test/1)")
        check("[[공지] 제목](https://a.test/1)", "<https://a.test/1|[공지] 제목>", "[[공지] 제목](https://a.test/1)")
    }

    @Test
    fun `주소의 괄호를 깨뜨리지 않고 엔티티처럼 보이는 글자도 원문 그대로 보인다`() {
        check("[위키](https://a.test/A_(b))", "<https://a.test/A_(b)|위키>", "[위키](https://a.test/A_%28b%29)")
        check("[표](https://a.test/?a&amp;b)", "<https://a.test/?a&amp;amp;b|표>", "[표](https://a.test/?a&amp;amp;b)")
        check("&lt;https://a.test/1&gt;", "&amp;lt;https://a.test/1&amp;gt;", "&amp;lt;https://a.test/1&amp;gt;")
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "<@U1>",
            "<!here>",
            "<#C1|기획>",
            "<!subteam^S1>",
            "<javascript:alert(1)|열기>",
            "<https://a.test/<@U1>|열기>",
            "[<@U1>](https://a.test/1)",
            "<https://a.test/1|<!here>>",
        ],
    )
    fun `링크에 끼워 넣어도 Slack 멘션이나 다른 제어 문법으로 해석되지 않는다`(source: String) {
        val control = Regex("<(?!https?://)")
        assertEquals(false, control.containsMatchIn(LinkedText(source).slack()))
        assertEquals(false, LinkedText(source).markdown().contains('<'))
    }

    @ParameterizedTest
    @ValueSource(strings = ["[", "[]", "(", "[a](https://a.test/(", "<https://a.test/|", "[a", "https://a.test/("])
    fun `닫히지 않은 링크가 최대 길이까지 반복돼도 본문을 그대로 남긴다`(piece: String) {
        val source = piece.repeat(4000 / piece.length)
        val restored =
            LinkedText(source)
                .slack()
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&amp;", "&")
        assertEquals(source, restored)
    }
}

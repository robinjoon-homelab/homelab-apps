package xyz.robinjoon.flowbook.access.adapter.inbound.web

import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.util.HtmlUtils
import java.nio.charset.StandardCharsets

/** 웹 화면이 생기기 전까지 서버가 직접 그리는 로그인과 승인 화면의 공통 틀이다. */
internal object HtmlPage {
    // form-action은 넣지 않는다. 승인한 뒤 클라이언트 주소로 돌아가는 이동까지 막는 브라우저가 있다.
    private const val POLICY = "default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; frame-ancestors 'none'"
    private val html = MediaType("text", "html", StandardCharsets.UTF_8)

    /** [body]에 넣는 외부 값은 부르는 쪽에서 [text]로 감싸야 한다. */
    fun respond(
        status: HttpStatus,
        title: String,
        body: String,
    ): ResponseEntity<String> =
        ResponseEntity
            .status(status)
            .contentType(html)
            .header("Content-Security-Policy", POLICY)
            .body(
                """
                <!doctype html>
                <html lang="ko">
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>${text(title)}</title>
                <style>
                :root { color-scheme: light dark; font-family: system-ui, sans-serif; line-height: 1.6; }
                body { max-width: 34rem; margin: 3rem auto; padding: 0 1rem; }
                dd { margin: 0 0 .75rem; overflow-wrap: anywhere; }
                dt, legend { font-weight: 600; }
                fieldset { margin: 0 0 1rem; }
                label { display: block; }
                button { font: inherit; padding: .4rem 1.2rem; }
                </style>
                </head>
                <body>
                <main>
                <h1>${text(title)}</h1>
                """.trimIndent() + "\n$body\n</main>\n</body>\n</html>\n",
            )

    fun text(value: String): String = HtmlUtils.htmlEscape(value, "UTF-8")
}

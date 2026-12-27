package xyz.robinjoon.flowbook.access.adapter.inbound.web

import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.web.csrf.CsrfToken
import xyz.robinjoon.flowbook.access.application.model.AuthorizationView
import xyz.robinjoon.flowbook.access.domain.Permission
import xyz.robinjoon.flowbook.access.domain.connection.Connection
import xyz.robinjoon.flowbook.application.model.SpaceSummary

internal object ApprovalPage {
    fun render(
        view: AuthorizationView,
        csrf: CsrfToken,
    ): ResponseEntity<String> =
        HtmlPage.respond(
            HttpStatus.OK,
            "에이전트 연결 승인",
            """
            |${clientOf(view)}
            |<form method="post" action="/oauth/authorize">
            |<input type="hidden" name="${csrf.parameterName}" value="${csrf.token}">
            |<input type="hidden" name="request" value="${view.request.id}">
            |<fieldset>
            |<legend>권한</legend>
            |${permissions(view.request.ask.requested ?: Permission.READ)}
            |</fieldset>
            |<fieldset>
            |<legend>스페이스</legend>
            |${spaces(view.spaces)}
            |</fieldset>
            |<p>승인하면 ${Connection.lifetime.toDays()}일 동안 연결됩니다. 그 전에도 언제든 회수할 수 있습니다.</p>
            |<button name="decision" value="approve">승인</button>
            |<button name="decision" value="deny" formnovalidate>거절</button>
            |</form>
            """.trimMargin(),
        )

    // 이름은 누구나 지어낼 수 있다. 서버가 확인한 호스트가 없으면 돌아갈 주소로 판단하게 한다.
    private fun clientOf(view: AuthorizationView): String {
        val source =
            view.client.host?.let { "<dt>확인한 출처</dt><dd>${HtmlPage.text(it)}</dd>" }
                ?: "<dt>확인한 출처</dt><dd>없음. 이름은 클라이언트가 직접 적은 값입니다.</dd>"
        return "<dl><dt>클라이언트</dt><dd>${HtmlPage.text(view.client.metadata.name)}</dd>$source" +
            "<dt>돌아갈 주소</dt><dd>${HtmlPage.text(view.request.ask.redirectUri)}</dd></dl>"
    }

    private fun permissions(selected: Permission): String =
        Permission.entries.joinToString("\n") {
            val checked = if (it == selected) " checked" else ""
            "<label><input type=\"radio\" name=\"permission\" value=\"${it.wire}\"$checked> ${describe(it)}</label>"
        }

    private fun describe(permission: Permission): String =
        when (permission) {
            Permission.READ -> "읽기"
            Permission.COMMENT -> "읽기와 댓글"
            Permission.EDIT -> "읽기, 댓글, 편집"
        }

    // 고른 것을 놓치고 전체를 허용하는 일이 없도록, 고를 스페이스가 있으면 범위를 미리 선택하지 않는다.
    private fun spaces(spaces: List<SpaceSummary>): String {
        if (spaces.isEmpty()) return range(ApprovalForm.ALL, "모든 스페이스 (앞으로 만들 스페이스 포함)", " checked")
        val choices =
            spaces.joinToString("\n") {
                "<label><input type=\"checkbox\" name=\"space\" value=\"${it.id}\"> ${HtmlPage.text(it.name)}</label>"
            }
        return range(ApprovalForm.ALL, "모든 스페이스 (앞으로 만들 스페이스 포함)", " required") + "\n" +
            range(ApprovalForm.SELECTED, "아래에서 고른 스페이스만", " required") + "\n" + choices
    }

    private fun range(
        value: String,
        label: String,
        attribute: String,
    ): String = "<label><input type=\"radio\" name=\"range\" value=\"$value\"$attribute> $label</label>"
}

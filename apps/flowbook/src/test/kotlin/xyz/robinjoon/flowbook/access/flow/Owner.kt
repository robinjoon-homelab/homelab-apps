package xyz.robinjoon.flowbook.access.flow

import org.assertj.core.api.Assertions.assertThat
import xyz.robinjoon.flowbook.access.AccessFixtures
import java.net.http.HttpResponse

fun Browser.signedIn(): Browser = apply { signIn(AccessFixtures.OWNER) }

/** 승인 화면을 열고 [choice]를 골라 양식을 보낸다. */
fun Browser.decide(
    approval: String,
    vararg choice: Pair<String, String>,
): HttpResponse<String> =
    submit("/oauth/authorize", "_csrf" to get(approval).csrf(), "request" to approval.substringAfter("request="), *choice)

/** 연결을 승인하고 클라이언트로 돌아가는 주소를 돌려준다. */
fun Browser.approve(
    client: McpClient,
    vararg choice: Pair<String, String>,
): String {
    val approved = decide(get(client.authorizeUrl()).location(), "decision" to "approve", *choice)
    assertThat(approved.statusCode()).isEqualTo(303)
    return approved.location()
}

fun codeIn(location: String): String = requireNotNull(parameter(location, "code"))

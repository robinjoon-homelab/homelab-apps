package xyz.robinjoon.agentdocs.access.adapter.inbound.web

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.authentication.BadCredentialsException
import org.springframework.security.oauth2.core.OAuth2AuthenticationException
import org.springframework.security.oauth2.core.OAuth2Error
import xyz.robinjoon.agentdocs.support.CapturedLogs
import java.util.UUID

class SignInFailureHandlerTest {
    @ParameterizedTest
    @ValueSource(strings = ["not_allowed", "oauth", "credentials"])
    fun `sign-in failures warn and redirect without exposing credentials`(failure: String) {
        val token = "gho_${UUID.randomUUID()}"
        val secret = "private-${UUID.randomUUID()}"
        val code = "provider-${UUID.randomUUID()}"
        val cause = BadCredentialsException("Authorization: Bearer $secret")
        val error =
            when (failure) {
                "credentials" -> BadCredentialsException("access_token=$token", cause)
                "oauth" -> OAuth2AuthenticationException(OAuth2Error(code), "refresh_token=$token", cause)
                else -> OAuth2AuthenticationException(OAuth2Error("not_allowed", "token=$token", null), cause)
            }
        val request = MockHttpServletRequest().apply { setParameter("code", code) }
        val response = MockHttpServletResponse()
        val destination = if (failure == "not_allowed") "/login?error=not_allowed" else "/login?error=failed"

        val logs = CapturedLogs.during { SignInFailureHandler().onAuthenticationFailure(request, response, error) }

        assertThat(response.status).isEqualTo(302)
        assertThat(response.redirectedUrl).isEqualTo(destination)
        assertThat(response.getHeaders("Location")).containsExactly(destination)
        assertThat(response.contentAsString).isEmpty()
        val headers = response.headerNames.associateWith { response.getHeaders(it) }
        assertThat(headers.toString()).doesNotContain(token, secret, code)
        assertThat(logs.fullText()).doesNotContain(token, secret, code)
        assertThat(logs.warningsFrom(SignInFailureHandler::class.java)).anySatisfy {
            assertThat(it).contains("GitHub sign-in failed", failure)
        }
    }
}

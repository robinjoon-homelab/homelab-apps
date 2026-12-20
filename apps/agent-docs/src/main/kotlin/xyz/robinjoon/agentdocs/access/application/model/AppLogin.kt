package xyz.robinjoon.agentdocs.access.application.model

class AppLogin(
    val issuer: String,
    val redirectUri: String,
    val state: String,
    val challenge: String,
    val method: String,
)

class AppLoginTicket(
    val issuer: String,
    val requestId: String,
)

enum class AppLoginError(
    val code: String,
) {
    DENIED("access_denied"),
    NOT_ALLOWED("not_allowed"),
    FAILED("failed"),
}

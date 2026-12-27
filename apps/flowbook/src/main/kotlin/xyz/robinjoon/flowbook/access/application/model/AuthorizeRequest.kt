package xyz.robinjoon.flowbook.access.application.model

/** 인가 주소에 붙어 온 값 그대로다. */
data class AuthorizeRequest(
    val responseType: String?,
    val clientId: String?,
    val redirectUri: String?,
    val state: String?,
    val pkce: PkceParameters,
    val target: TargetParameters,
)

data class PkceParameters(
    val challenge: String?,
    val method: String?,
)

data class TargetParameters(
    val scope: String?,
    val resources: List<String>,
)

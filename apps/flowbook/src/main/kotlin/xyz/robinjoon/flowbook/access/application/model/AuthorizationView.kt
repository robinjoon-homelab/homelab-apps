package xyz.robinjoon.flowbook.access.application.model

import xyz.robinjoon.flowbook.access.domain.authorization.AuthorizationRequest
import xyz.robinjoon.flowbook.access.domain.client.OAuthClient
import xyz.robinjoon.flowbook.application.model.SpaceSummary

data class AuthorizationView(
    val request: AuthorizationRequest,
    val client: OAuthClient,
    val spaces: List<SpaceSummary>,
)

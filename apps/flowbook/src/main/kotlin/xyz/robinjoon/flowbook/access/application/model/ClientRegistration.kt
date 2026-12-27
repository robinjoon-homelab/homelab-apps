package xyz.robinjoon.flowbook.access.application.model

data class ClientRegistration(
    val clientName: String?,
    val redirectUris: List<String>,
    val tokenEndpointAuthMethod: String?,
    val grantTypes: List<String>,
)

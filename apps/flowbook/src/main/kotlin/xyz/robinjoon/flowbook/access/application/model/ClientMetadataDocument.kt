package xyz.robinjoon.flowbook.access.application.model

data class ClientMetadataDocument(
    val clientId: String?,
    val clientName: String?,
    val redirectUris: List<String>,
    val tokenEndpointAuthMethod: String?,
)

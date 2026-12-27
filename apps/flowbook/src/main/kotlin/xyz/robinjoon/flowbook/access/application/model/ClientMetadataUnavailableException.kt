package xyz.robinjoon.flowbook.access.application.model

class ClientMetadataUnavailableException(
    clientId: String,
    cause: Throwable?,
) : RuntimeException("the client metadata document at $clientId could not be read", cause)

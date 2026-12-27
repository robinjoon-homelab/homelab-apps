package xyz.robinjoon.flowbook.access.application.port.output

import xyz.robinjoon.flowbook.access.application.model.ClientMetadataDocument

interface ClientMetadataSource {
    /** 읽지 못하면 [xyz.robinjoon.flowbook.access.application.model.ClientMetadataUnavailableException]이다. */
    fun fetch(clientId: String): ClientMetadataDocument
}

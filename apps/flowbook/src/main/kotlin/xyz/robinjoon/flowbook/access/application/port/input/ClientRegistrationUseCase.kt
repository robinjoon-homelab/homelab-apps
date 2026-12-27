package xyz.robinjoon.flowbook.access.application.port.input

import xyz.robinjoon.flowbook.access.application.model.ClientRegistration
import xyz.robinjoon.flowbook.access.domain.client.OAuthClient

interface ClientRegistrationUseCase {
    fun register(registration: ClientRegistration): OAuthClient
}

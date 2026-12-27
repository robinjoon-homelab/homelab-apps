package xyz.robinjoon.flowbook.access.application.service

import org.springframework.transaction.annotation.Transactional
import xyz.robinjoon.flowbook.access.application.model.ClientRegistration
import xyz.robinjoon.flowbook.access.application.port.input.ClientRegistrationUseCase
import xyz.robinjoon.flowbook.access.domain.client.OAuthClient

/** 누구나 등록할 수 있지만 등록만으로는 아무 권한도 생기지 않는다. 연결은 소유자가 따로 승인한다. */
@Transactional
class ClientRegistrationService(
    private val directory: ClientDirectory,
) : ClientRegistrationUseCase {
    override fun register(registration: ClientRegistration): OAuthClient = directory.register(registration)
}

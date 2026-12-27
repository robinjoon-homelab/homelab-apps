package xyz.robinjoon.flowbook.config

import xyz.robinjoon.flowbook.access.adapter.outbound.crypto.SecureRandomSecretSource
import xyz.robinjoon.flowbook.access.adapter.outbound.persistence.ExposedAuthorizationRequestRepository
import xyz.robinjoon.flowbook.access.adapter.outbound.persistence.ExposedConnectionRepository
import xyz.robinjoon.flowbook.access.adapter.outbound.persistence.ExposedOAuthClientRepository
import xyz.robinjoon.flowbook.access.adapter.outbound.persistence.ExposedWebSessionRepository
import xyz.robinjoon.flowbook.access.application.port.output.AuthorizationRequestRepository
import xyz.robinjoon.flowbook.access.application.port.output.ConnectionRepository
import xyz.robinjoon.flowbook.access.application.port.output.OAuthClientRepository
import xyz.robinjoon.flowbook.access.application.port.output.SecretSource
import xyz.robinjoon.flowbook.access.application.port.output.WebSessionRepository
import java.time.Clock

/** 유스케이스들이 함께 쓰는 출력 포트와 시계. */
class AccessPorts(
    val clock: Clock,
) {
    val sessions: WebSessionRepository = ExposedWebSessionRepository()
    val clients: OAuthClientRepository = ExposedOAuthClientRepository()
    val requests: AuthorizationRequestRepository = ExposedAuthorizationRequestRepository()
    val connections: ConnectionRepository = ExposedConnectionRepository()
    val secrets: SecretSource = SecureRandomSecretSource()
}

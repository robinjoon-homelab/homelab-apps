package xyz.robinjoon.agentdocs.access.application.port.input

import xyz.robinjoon.agentdocs.access.application.model.CodeGrant
import xyz.robinjoon.agentdocs.access.application.model.RefreshGrant
import xyz.robinjoon.agentdocs.access.application.model.TokenSet

// The token endpoint. Failures are OAuthException with the standard error code.
interface TokenUseCase {
    // 인가 코드를 한 번만 교환하고 사용자가 승인한 연결을 만든다.
    fun exchange(grant: CodeGrant): TokenSet

    // Rotates both tokens; the old refresh token stops working.
    fun refresh(grant: RefreshGrant): TokenSet
}

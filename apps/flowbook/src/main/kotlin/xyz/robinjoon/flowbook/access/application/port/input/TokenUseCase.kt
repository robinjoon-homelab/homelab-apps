package xyz.robinjoon.flowbook.access.application.port.input

import xyz.robinjoon.flowbook.access.application.model.CodeGrant
import xyz.robinjoon.flowbook.access.application.model.RefreshGrant
import xyz.robinjoon.flowbook.access.application.model.TokenSet

/** 실패하면 [xyz.robinjoon.flowbook.access.application.model.OAuthException]이다. */
interface TokenUseCase {
    fun exchange(grant: CodeGrant): TokenSet

    /** 접근 토큰과 갱신 토큰을 모두 바꾼다. 이전 토큰은 바로 쓸 수 없다. */
    fun refresh(grant: RefreshGrant): TokenSet

    /** 토큰이 속한 연결을 끝낸다. 모르는 토큰은 이미 끝난 것으로 본다(RFC 7009 2.2). */
    fun revoke(token: String?)
}

package xyz.robinjoon.flowbook.access.application.port.input

import xyz.robinjoon.flowbook.access.application.model.SignedIn

interface WebSessionUseCase {
    /** GitHub이 확인한 계정으로 로그인을 시작하고 쿠키에 담을 토큰을 돌려준다. 소유자가 아니면 [SignInRefusedException]이다. */
    fun start(login: String): String

    fun signedIn(token: String): SignedIn?

    fun end(token: String)
}

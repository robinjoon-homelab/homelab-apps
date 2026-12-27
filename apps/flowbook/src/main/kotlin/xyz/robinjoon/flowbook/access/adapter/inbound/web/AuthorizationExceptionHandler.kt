package xyz.robinjoon.flowbook.access.adapter.inbound.web

import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import xyz.robinjoon.flowbook.access.application.port.input.AuthorizationRequestNotFoundException
import xyz.robinjoon.flowbook.access.domain.InvalidAccessException

@RestControllerAdvice(assignableTypes = [AuthorizationController::class])
class AuthorizationExceptionHandler {
    @ExceptionHandler(AuthorizationRequestNotFoundException::class)
    fun handleNotFound(): ResponseEntity<String> =
        HtmlPage.respond(
            HttpStatus.NOT_FOUND,
            "기다리는 연결 요청이 없습니다",
            "<p>10분이 지났거나 이미 승인 또는 거절한 요청입니다. 에이전트에서 연결을 다시 시작하세요.</p>",
        )

    @ExceptionHandler(InvalidAccessException::class)
    fun handleInvalid(): ResponseEntity<String> =
        HtmlPage.respond(
            HttpStatus.BAD_REQUEST,
            "승인하지 못했습니다",
            "<p>뒤로 가서 권한을 하나 고르고, 모든 스페이스와 고른 스페이스 중 하나만 선택하세요.</p>",
        )
}

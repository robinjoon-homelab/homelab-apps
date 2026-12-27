package xyz.robinjoon.flowbook.access.adapter.inbound.web

import org.springframework.http.CacheControl
import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import xyz.robinjoon.flowbook.access.application.model.OAuthException
import xyz.robinjoon.flowbook.access.application.port.input.ConnectionNotFoundException

@RestControllerAdvice(assignableTypes = [TokenController::class, RegistrationController::class, ConnectionController::class])
class AccessExceptionHandler {
    @ExceptionHandler
    fun handleOAuth(exception: OAuthException): ResponseEntity<Map<String, String>> =
        ResponseEntity
            .badRequest()
            .cacheControl(CacheControl.noStore())
            .body(mapOf("error" to exception.error, "error_description" to exception.message.orEmpty()))

    @ExceptionHandler
    fun handleNotFound(exception: ConnectionNotFoundException): ProblemDetail =
        ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.message)
}

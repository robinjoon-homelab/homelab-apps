package com.example.template.homelab.adapter.inbound.web

import com.example.template.homelab.application.port.input.AdapterNotFoundException
import com.example.template.homelab.domain.adapter.AdapterRuleViolation
import com.example.template.homelab.domain.adapter.SettingsConflictException
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import tools.jackson.core.JacksonException

@RestControllerAdvice(assignableTypes = [HomelabAdapterController::class])
@Order(Ordered.HIGHEST_PRECEDENCE)
class HomelabAdapterExceptionHandler {
    @ExceptionHandler
    fun invalid(failure: AdapterRuleViolation): ProblemDetail =
        ProblemDetail
            .forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, failure.message.orEmpty())
            .also { it.setProperty("field", failure.field) }

    @ExceptionHandler
    fun conflict(failure: SettingsConflictException): ProblemDetail =
        ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, failure.message.orEmpty())

    @ExceptionHandler
    fun missing(failure: AdapterNotFoundException): ProblemDetail =
        ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, failure.message.orEmpty())

    @ExceptionHandler(HttpMessageNotReadableException::class, JacksonException::class)
    fun unreadable(): ProblemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "보낸 설정의 형식과 필수값을 확인하세요.")
}

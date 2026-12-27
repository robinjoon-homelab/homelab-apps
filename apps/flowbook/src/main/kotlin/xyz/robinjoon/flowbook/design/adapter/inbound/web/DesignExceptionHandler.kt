package xyz.robinjoon.flowbook.design.adapter.inbound.web

import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import xyz.robinjoon.flowbook.design.application.port.input.DesignFailure
import xyz.robinjoon.flowbook.design.application.port.input.ForbiddenException
import xyz.robinjoon.flowbook.design.application.port.input.NotAnImageException
import xyz.robinjoon.flowbook.design.application.port.input.NotFoundException
import xyz.robinjoon.flowbook.design.application.port.input.TrashedException
import xyz.robinjoon.flowbook.design.application.port.input.UploadClosedException
import xyz.robinjoon.flowbook.design.application.port.input.UploadFailure
import xyz.robinjoon.flowbook.design.domain.InvalidValueException

@RestControllerAdvice(assignableTypes = [BrowseController::class, ThreadController::class, UploadController::class, AssetController::class])
class DesignExceptionHandler {
    @ExceptionHandler
    fun handle(failure: DesignFailure): ProblemDetail =
        when (failure) {
            is NotFoundException -> {
                problem(HttpStatus.NOT_FOUND, "There is no such ${failure.what}, or you cannot see it.")
            }

            is ForbiddenException -> {
                problem(HttpStatus.FORBIDDEN, "You may not do this.")
            }

            is TrashedException -> {
                problem(HttpStatus.CONFLICT, "This flow is in the trash.")
            }

            else -> {
                problem(HttpStatus.CONFLICT, failure.message.orEmpty())
            }
        }

    @ExceptionHandler
    fun handle(failure: UploadFailure): ProblemDetail =
        when (failure) {
            is UploadClosedException -> {
                problem(
                    HttpStatus.FORBIDDEN,
                    "This upload was used or has expired. Ask the upload tool for a new one.",
                )
            }

            is NotAnImageException -> {
                problem(HttpStatus.UNPROCESSABLE_CONTENT, "Send one whole PNG, JPEG, WebP or GIF file.")
            }
        }

    @ExceptionHandler
    fun handle(invalid: InvalidValueException): ProblemDetail = problem(HttpStatus.BAD_REQUEST, "${invalid.field} is not valid.")

    /** 형식이 틀린 ID는 없는 것과 같다. */
    @ExceptionHandler
    fun handle(mismatch: MethodArgumentTypeMismatchException): ProblemDetail =
        if (mismatch.parameter.hasParameterAnnotation(PathVariable::class.java)) {
            problem(HttpStatus.NOT_FOUND, "There is no such ${mismatch.name}, or you cannot see it.")
        } else {
            problem(HttpStatus.BAD_REQUEST, "${mismatch.name} is not valid.")
        }

    private fun problem(
        status: HttpStatus,
        detail: String,
    ): ProblemDetail = ProblemDetail.forStatusAndDetail(status, detail)
}

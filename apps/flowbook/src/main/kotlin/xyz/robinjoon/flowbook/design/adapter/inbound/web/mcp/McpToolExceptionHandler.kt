package xyz.robinjoon.flowbook.design.adapter.inbound.web.mcp

import xyz.robinjoon.flowbook.design.application.port.input.BaseRequiredException
import xyz.robinjoon.flowbook.design.application.port.input.ConflictException
import xyz.robinjoon.flowbook.design.application.port.input.DesignFailure
import xyz.robinjoon.flowbook.design.application.port.input.ForbiddenException
import xyz.robinjoon.flowbook.design.application.port.input.NotFoundException
import xyz.robinjoon.flowbook.design.application.port.input.OperationReusedException
import xyz.robinjoon.flowbook.design.application.port.input.RejectedException
import xyz.robinjoon.flowbook.design.application.port.input.TrashedException
import xyz.robinjoon.flowbook.design.domain.InvalidValueException
import xyz.robinjoon.flowbook.design.domain.TakenException

/** 아는 실패를 짧은 JSON으로 바꾼다. 나머지는 그대로 던져 바깥 경계가 처리하게 한다. */
internal object McpToolExceptionHandler {
    fun handle(call: () -> Map<String, Any?>): Map<String, Any?> =
        try {
            call()
        } catch (failure: DesignFailure) {
            answer(failure)
        } catch (invalid: InvalidInputException) {
            error("invalid", "at" to invalid.at, "values" to invalid.values)
        } catch (invalid: InvalidValueException) {
            error("invalid", "at" to invalid.field)
        } catch (taken: TakenException) {
            error("taken", "at" to taken.field)
        }

    private fun answer(failure: DesignFailure): Map<String, Any?> =
        when (failure) {
            is NotFoundException -> {
                error("not_found", "at" to failure.what)
            }

            is ForbiddenException -> {
                error("forbidden")
            }

            is RejectedException -> {
                error("rejected") + FindingJson.located(failure.findings)
            }

            is ConflictException -> {
                error(
                    "conflict",
                    "version" to failure.version,
                    "current" to failure.current.map(CurrentValueJson::write),
                )
            }

            is BaseRequiredException -> {
                error("base_required", "version" to failure.version)
            }

            is OperationReusedException -> {
                error("op_reused")
            }

            is TrashedException -> {
                error("trashed")
            }
        }

    private fun error(
        code: String,
        vararg details: Pair<String, Any?>,
    ): Map<String, Any> = mapOf("error" to code) + compact(*details)
}

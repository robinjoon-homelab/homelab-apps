package com.example.template.homelab.adapter.inbound.web

import com.example.template.homelab.application.model.RequestDetail
import com.example.template.homelab.application.model.RequestFilter
import com.example.template.homelab.application.model.RequestPage
import com.example.template.homelab.application.model.RequestStatus
import com.example.template.homelab.application.port.input.RequestHistoryUseCase
import org.springframework.dao.DataAccessException
import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.transaction.TransactionException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import java.util.UUID

@RestController
@RequestMapping("/admin/requests/data")
class HomelabRequestController(
    private val history: RequestHistoryUseCase,
) {
    @GetMapping
    fun list(
        @RequestParam(required = false) adapterId: UUID?,
        @RequestParam(required = false) status: RequestStatus?,
        @RequestParam(defaultValue = "1") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
    ): RequestPage {
        if (page < 1 || size !in 1..100) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "페이지는 1 이상, 페이지 크기는 1~100을 입력하세요.")
        }
        return history.list(RequestFilter(adapterId, status, page, size))
    }

    @GetMapping("/{id}")
    fun detail(
        @PathVariable id: UUID,
    ): RequestDetail = history.find(id) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "보관된 요청이 없습니다.")

    @ExceptionHandler(DataAccessException::class, TransactionException::class)
    fun unavailable(): ProblemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "최근 요청 이력을 지금 조회할 수 없습니다.")
}

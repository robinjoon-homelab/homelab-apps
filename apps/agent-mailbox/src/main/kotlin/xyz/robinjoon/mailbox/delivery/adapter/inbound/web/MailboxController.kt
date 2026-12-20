package xyz.robinjoon.mailbox.delivery.adapter.inbound.web

import org.springframework.core.io.ClassPathResource
import org.springframework.http.HttpStatus
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MissingRequestHeaderException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.bind.annotation.RestControllerAdvice
import xyz.robinjoon.mailbox.delivery.application.model.Ack
import xyz.robinjoon.mailbox.delivery.application.model.Claim
import xyz.robinjoon.mailbox.delivery.application.model.Renew
import xyz.robinjoon.mailbox.delivery.application.model.Reply
import xyz.robinjoon.mailbox.delivery.application.model.Send
import xyz.robinjoon.mailbox.delivery.application.port.input.MailboxUseCase
import xyz.robinjoon.mailbox.delivery.domain.letter.agents
import java.util.UUID

data class Token(
    val claimToken: UUID,
)

data class Answer(
    val claimToken: UUID,
    val text: String,
    val mention: String? = null,
)

@RestController
@RequestMapping("/v1")
class MailboxController(
    private val mailbox: MailboxUseCase,
) {
    @GetMapping("", "/", "/docs", produces = ["text/plain;charset=UTF-8"])
    fun guide() = ClassPathResource("agent-guide.txt")

    @GetMapping("/docs/index.html", produces = ["text/html;charset=UTF-8"])
    fun htmlGuide() = ClassPathResource("static/docs/index.html")

    @GetMapping("/agents")
    fun addresses() = agents

    @GetMapping("/inbox")
    fun inbox(
        @RequestParam agent: String,
        @RequestParam cursor: UUID?,
    ) = mailbox.inbox(agent, cursor)

    @GetMapping("/channels")
    fun channels(
        @RequestParam agent: String,
    ) = mailbox.channels(agent)

    @GetMapping("/channels/{id}/messages")
    fun history(
        @RequestParam agent: String,
        @PathVariable id: String,
        @RequestParam cursor: UUID?,
    ) = mailbox.history(agent, id, cursor)

    @GetMapping("/messages/{id}/thread")
    fun thread(
        @RequestParam agent: String,
        @PathVariable id: UUID,
        @RequestParam cursor: UUID?,
    ) = mailbox.thread(agent, id, cursor)

    @PostMapping("/messages")
    fun send(
        @RequestParam agent: String,
        @RequestHeader("Idempotency-Key") key: String,
        @RequestBody request: Send,
    ) = mailbox.write(agent, key, request)

    @PostMapping("/inbox/{id}/claim")
    fun claim(
        @RequestParam agent: String,
        @PathVariable id: UUID,
        @RequestHeader("Idempotency-Key") key: String,
    ) = mailbox.write(agent, key, Claim(id))

    @PostMapping("/inbox/{id}/reply")
    fun reply(
        @RequestParam agent: String,
        @PathVariable id: UUID,
        @RequestHeader("Idempotency-Key") key: String,
        @RequestBody request: Answer,
    ) = mailbox.write(agent, key, Reply(id, request.claimToken, request.text, request.mention))

    @PostMapping("/inbox/{id}/ack")
    fun ack(
        @RequestParam agent: String,
        @PathVariable id: UUID,
        @RequestHeader("Idempotency-Key") key: String,
        @RequestBody request: Token,
    ) = mailbox.write(agent, key, Ack(id, request.claimToken))

    @PostMapping("/inbox/{id}/renew")
    fun renew(
        @RequestParam agent: String,
        @PathVariable id: UUID,
        @RequestHeader("Idempotency-Key") key: String,
        @RequestBody request: Token,
    ) = mailbox.write(agent, key, Renew(id, request.claimToken))
}

@RestControllerAdvice(assignableTypes = [MailboxController::class, RelayController::class, DeliveryStatusController::class])
class MailboxErrors {
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(IllegalArgumentException::class, HttpMessageNotReadableException::class, MissingRequestHeaderException::class)
    fun invalid() = mapOf("error" to "invalid_request")

    @ResponseStatus(HttpStatus.CONFLICT)
    @ExceptionHandler(IllegalStateException::class)
    fun conflict() = mapOf("error" to "conflict")

    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(NoSuchElementException::class)
    fun missing() = mapOf("error" to "not_found")
}

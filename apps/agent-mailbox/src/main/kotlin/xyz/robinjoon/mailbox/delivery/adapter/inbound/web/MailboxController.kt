package xyz.robinjoon.mailbox.delivery.adapter.inbound.web

import org.springframework.core.io.ClassPathResource
import org.springframework.http.HttpStatus
import org.springframework.http.converter.HttpMessageNotReadableException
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
import xyz.robinjoon.mailbox.delivery.application.model.Ack
import xyz.robinjoon.mailbox.delivery.application.model.Claim
import xyz.robinjoon.mailbox.delivery.application.model.Renew
import xyz.robinjoon.mailbox.delivery.application.model.Reply
import xyz.robinjoon.mailbox.delivery.application.model.Send
import xyz.robinjoon.mailbox.delivery.application.port.input.MailboxUseCase
import xyz.robinjoon.mailbox.delivery.domain.letter.CHANNEL
import xyz.robinjoon.mailbox.delivery.domain.letter.MAC
import xyz.robinjoon.mailbox.delivery.domain.letter.agents
import java.util.UUID

data class Token(
    val claimToken: UUID,
)

data class Answer(
    val claimToken: UUID,
    val text: String,
    val action: String? = null,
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

    @GetMapping("/slack/channels")
    fun channels(
        @RequestParam agent: String,
    ): List<String> {
        require(agent in agents && agent != MAC)
        return listOf(CHANNEL)
    }

    @GetMapping("/slack/channels/{id}/messages", "/slack/channels/{id}/threads/{ts}")
    fun history(
        @RequestParam agent: String,
        @PathVariable id: String,
        @PathVariable ts: UUID?,
        @RequestParam cursor: UUID?,
    ) = mailbox.history(agent, id, ts, cursor)

    @PostMapping("/messages")
    fun send(
        @RequestParam agent: String,
        @RequestHeader("Idempotency-Key") key: String?,
        @RequestBody request: Send,
    ) = mailbox.write(agent, key, request)

    @PostMapping("/inbox/{id}/claim")
    fun claim(
        @RequestParam agent: String,
        @PathVariable id: UUID,
        @RequestHeader("Idempotency-Key") key: String?,
    ) = mailbox.write(agent, key, Claim(id))

    @PostMapping("/inbox/{id}/reply")
    fun reply(
        @RequestParam agent: String,
        @PathVariable id: UUID,
        @RequestHeader("Idempotency-Key") key: String?,
        @RequestBody request: Answer,
    ) = mailbox.write(agent, key, Reply(id, request.claimToken, request.text, request.mention, request.action))

    @PostMapping("/inbox/{id}/ack")
    fun ack(
        @RequestParam agent: String,
        @PathVariable id: UUID,
        @RequestHeader("Idempotency-Key") key: String?,
        @RequestBody request: Token,
    ) = mailbox.write(agent, key, Ack(id, request.claimToken))

    @PostMapping("/inbox/{id}/renew")
    fun renew(
        @RequestParam agent: String,
        @PathVariable id: UUID,
        @RequestHeader("Idempotency-Key") key: String?,
        @RequestBody request: Token,
    ) = mailbox.write(agent, key, Renew(id, request.claimToken))

    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler(IllegalArgumentException::class, HttpMessageNotReadableException::class)
    fun invalid() = mapOf("error" to "invalid_request")

    @ResponseStatus(HttpStatus.CONFLICT)
    @ExceptionHandler(IllegalStateException::class)
    fun conflict() = mapOf("error" to "conflict")

    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(NoSuchElementException::class)
    fun missing() = mapOf("error" to "not_found")
}

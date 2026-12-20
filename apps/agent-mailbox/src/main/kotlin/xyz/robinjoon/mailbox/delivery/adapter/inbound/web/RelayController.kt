package xyz.robinjoon.mailbox.delivery.adapter.inbound.web

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import xyz.robinjoon.mailbox.delivery.application.model.Delivered
import xyz.robinjoon.mailbox.delivery.application.model.Finalize
import xyz.robinjoon.mailbox.delivery.application.model.Published
import xyz.robinjoon.mailbox.delivery.application.model.Register
import xyz.robinjoon.mailbox.delivery.application.model.Reserve
import xyz.robinjoon.mailbox.delivery.application.port.input.DeliveryStatusUseCase
import xyz.robinjoon.mailbox.delivery.application.port.input.RelayUseCase
import java.util.UUID

data class DeliveryProof(
    val claimToken: UUID,
    val receipt: String,
)

data class FinalAnswer(
    val sessionRef: String,
    val text: String,
)

data class PublicationProof(
    val slackTs: String,
    val slackChannel: String,
)

@RestController
@ConditionalOnProperty(name = ["MAILBOX_MODE"], havingValue = "live")
@RequestMapping("/v1/relay")
class RelayController(
    private val relay: RelayUseCase,
) {
    @PostMapping("/sessions")
    fun sessions(
        @RequestHeader("Idempotency-Key") key: String,
        @RequestBody request: Register,
    ) = relay.relay(key, request)

    @PostMapping("/outbox")
    fun outbox(
        @RequestHeader("Idempotency-Key") key: String,
        @RequestBody request: Reserve,
    ) = relay.relay(key, request)

    @PostMapping("/{id}/delivered")
    fun delivered(
        @PathVariable id: UUID,
        @RequestHeader("Idempotency-Key") key: String,
        @RequestBody request: DeliveryProof,
    ) = relay.relay(key, Delivered(id, request.claimToken, request.receipt))

    @PostMapping("/{id}/finalize")
    fun finish(
        @PathVariable id: UUID,
        @RequestHeader("Idempotency-Key") key: String,
        @RequestBody request: FinalAnswer,
    ) = relay.relay(key, Finalize(id, request.sessionRef, request.text))

    @PostMapping("/{id}/published")
    fun published(
        @PathVariable id: UUID,
        @RequestHeader("Idempotency-Key") key: String,
        @RequestBody request: PublicationProof,
    ) = relay.relay(key, Published(id, request.slackTs, request.slackChannel))

    @GetMapping("/pending")
    fun pending(
        @RequestParam cursor: UUID?,
    ) = relay.pending(cursor)
}

@RestController
@ConditionalOnProperty(name = ["MAILBOX_MODE"], havingValue = "live")
class DeliveryStatusController(
    private val service: DeliveryStatusUseCase,
) {
    @GetMapping("/v1/messages/{id}/status")
    fun status(
        @RequestParam agent: String,
        @PathVariable id: UUID,
    ) = service.status(agent, id)
}

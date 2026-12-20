package xyz.robinjoon.mailbox.config

import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.env.Environment
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import xyz.robinjoon.mailbox.delivery.adapter.outbound.persistence.PostgresMailboxStore
import xyz.robinjoon.mailbox.delivery.application.port.input.DispatchUseCase
import xyz.robinjoon.mailbox.delivery.application.port.output.MailboxStore
import xyz.robinjoon.mailbox.delivery.application.port.output.SlackPort
import xyz.robinjoon.mailbox.delivery.application.service.DeliveryStatusService
import xyz.robinjoon.mailbox.delivery.application.service.DispatchService
import xyz.robinjoon.mailbox.delivery.application.service.MailboxChannels
import xyz.robinjoon.mailbox.delivery.application.service.MailboxService
import xyz.robinjoon.mailbox.delivery.application.service.MailboxSettings
import xyz.robinjoon.mailbox.delivery.application.service.MessageDelivery
import xyz.robinjoon.mailbox.delivery.application.service.SlackDispatch
import java.time.Clock

@Configuration
@EnableScheduling
class MailboxConfig(
    private val env: Environment,
) {
    private val clock = Clock.systemUTC()

    private fun csv(
        name: String,
        default: String = "",
    ) = env
        .getProperty(name, default)
        .split(",")
        .map(String::trim)
        .filter(String::isNotBlank)
        .toSet()

    @Bean
    fun mailboxStore(): MailboxStore = PostgresMailboxStore()

    @Bean
    fun mailboxChannels(
        store: MailboxStore,
        slack: SlackPort,
    ): MailboxChannels {
        val settings =
            MailboxSettings(
                env.getProperty("MAILBOX_SLACK_TEAM_ID", "").trim(),
                csv("MAILBOX_RELAY_CHANNELS"),
                csv("MAILBOX_OUTBOUND_AGENTS", "dot,muse,pickle"),
                csv("MAILBOX_SLACK_ALLOWED_USERS"),
            )
        return MailboxChannels(store, slack, settings)
    }

    @Bean
    fun delivery(
        store: MailboxStore,
        rooms: MailboxChannels,
    ) = MessageDelivery(store, rooms, clock)

    @Bean
    fun mailbox(
        store: MailboxStore,
        rooms: MailboxChannels,
        delivery: MessageDelivery,
    ) = MailboxService(store, rooms, delivery, clock)

    @Bean
    fun dispatch(
        store: MailboxStore,
        rooms: MailboxChannels,
        delivery: MessageDelivery,
    ): DispatchUseCase = DispatchService(store, rooms, delivery, clock)

    @Bean
    fun deliveryStatus(
        store: MailboxStore,
        rooms: MailboxChannels,
    ) = DeliveryStatusService(store, rooms, clock)

    @Bean
    fun mailboxJobs(
        queue: DispatchUseCase,
        slack: SlackPort,
    ) = MailboxJobs(queue, SlackDispatch(queue, slack))
}

class MailboxJobs(
    private val queue: DispatchUseCase,
    private val worker: SlackDispatch,
) {
    private val log = LoggerFactory.getLogger(MailboxJobs::class.java)

    @Scheduled(fixedDelay = 1000)
    fun dispatch() {
        worker.runOnce()
    }

    @Scheduled(fixedDelay = 30000)
    fun maintain() {
        for (alert in queue.maintain()) log.warn("우편함 요청 처리 지연 또는 보류 {}", alert)
    }
}

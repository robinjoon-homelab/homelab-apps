package xyz.robinjoon.mailbox.config

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import xyz.robinjoon.mailbox.delivery.application.port.input.MailboxUseCase
import xyz.robinjoon.mailbox.delivery.application.service.MailboxService
import java.time.Clock

@Configuration
@ConditionalOnProperty(
    name = ["MAILBOX_MODE"],
    havingValue = "mock",
    matchIfMissing = true,
)
class MailboxConfig {
    @Bean
    fun mailbox(): MailboxUseCase = MailboxService(Clock.systemUTC())
}

package xyz.robinjoon.mailbox.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import xyz.robinjoon.mailbox.delivery.application.port.input.MailboxUseCase
import xyz.robinjoon.mailbox.delivery.application.service.MailboxService
import java.time.Clock

@Configuration
class MailboxConfig {
    @Bean
    fun mailbox(): MailboxUseCase = MailboxService(Clock.systemUTC())
}

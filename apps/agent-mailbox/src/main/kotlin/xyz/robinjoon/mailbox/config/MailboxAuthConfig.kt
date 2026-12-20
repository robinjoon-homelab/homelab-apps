package xyz.robinjoon.mailbox.config

import jakarta.servlet.DispatcherType
import org.springframework.boot.web.servlet.FilterRegistrationBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.Ordered
import org.springframework.core.env.Environment
import xyz.robinjoon.mailbox.delivery.adapter.inbound.web.MailboxAuthFilter
import java.util.EnumSet

@Configuration
class MailboxAuthConfig {
    @Bean
    fun mailboxAuth(environment: Environment): FilterRegistrationBean<MailboxAuthFilter> =
        FilterRegistrationBean(MailboxAuthFilter(environment)).apply {
            order = Ordered.HIGHEST_PRECEDENCE + 1
            setDispatcherTypes(EnumSet.allOf(DispatcherType::class.java))
        }
}

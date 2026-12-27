package xyz.robinjoon.tosstrading.config

import homelab.admin.login.AdminSecurityProperties
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableScheduling
import tools.jackson.databind.ObjectMapper
import xyz.robinjoon.tosstrading.trading.adapter.inbound.schedule.MarketPoller
import xyz.robinjoon.tosstrading.trading.adapter.outbound.persistence.ExposedPaperAccountRepository
import xyz.robinjoon.tosstrading.trading.adapter.outbound.security.AesCredentialVault
import xyz.robinjoon.tosstrading.trading.adapter.outbound.toss.TossMarketDataAdapter
import xyz.robinjoon.tosstrading.trading.application.port.input.CheckMarketUseCase
import xyz.robinjoon.tosstrading.trading.application.port.input.TradingUseCase
import xyz.robinjoon.tosstrading.trading.application.port.output.CredentialVault
import xyz.robinjoon.tosstrading.trading.application.port.output.MarketDataGateway
import xyz.robinjoon.tosstrading.trading.application.port.output.PaperAccountRepository
import xyz.robinjoon.tosstrading.trading.application.service.MarketCheckService
import xyz.robinjoon.tosstrading.trading.application.service.PaperLedger
import xyz.robinjoon.tosstrading.trading.application.service.TradingService
import java.time.Clock

@ConfigurationProperties("app")
class TradingProperties(
    val encryptionKey: String,
)

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(TradingProperties::class)
@EnableScheduling
class TradingConfig {
    @Bean
    fun clock(): Clock = Clock.systemUTC()

    @Bean
    fun paperAccountRepository(mapper: ObjectMapper): PaperAccountRepository = ExposedPaperAccountRepository(mapper)

    @Bean
    fun paperLedger(accounts: PaperAccountRepository) = PaperLedger(accounts)

    @Bean
    fun credentialVault(properties: TradingProperties): CredentialVault = AesCredentialVault(properties.encryptionKey)

    @Bean
    fun marketData(clock: Clock) = TossMarketDataAdapter(clock)

    @Bean
    fun trading(
        ledger: PaperLedger,
        vault: CredentialVault,
        market: MarketDataGateway,
        clock: Clock,
    ): TradingUseCase = TradingService(ledger, vault, market, clock)

    @Bean
    fun checkMarket(
        ledger: PaperLedger,
        vault: CredentialVault,
        market: MarketDataGateway,
        clock: Clock,
    ): CheckMarketUseCase = MarketCheckService(ledger, vault, market, clock)

    @Bean
    @ConditionalOnProperty(name = ["app.polling"], havingValue = "true", matchIfMissing = true)
    fun marketPoller(
        checks: CheckMarketUseCase,
        admin: AdminSecurityProperties,
    ): MarketPoller? = if (admin.enabled) MarketPoller(checks) else null
}

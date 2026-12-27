package xyz.robinjoon.tosstrading.trading.adapter.inbound.schedule

import org.springframework.scheduling.annotation.Scheduled
import xyz.robinjoon.tosstrading.trading.application.port.input.CheckMarketUseCase

class MarketPoller(
    private val checks: CheckMarketUseCase,
) {
    @Scheduled(fixedDelay = 5000, initialDelay = 5000)
    fun poll() {
        checks.checkMarket()
    }
}

package xyz.robinjoon.tosstrading.trading.application.port.input

import xyz.robinjoon.tosstrading.trading.application.model.Dashboard
import xyz.robinjoon.tosstrading.trading.application.model.TossKeys
import java.math.BigDecimal

interface TradingUseCase {
    fun dashboard(): Dashboard

    fun connect(keys: TossKeys)

    fun changeLimit(limit: BigDecimal)

    fun start()

    fun stop()
}

class TradingRejected(
    val reason: Rejection,
) : RuntimeException(reason.name)

enum class Rejection {
    INVALID_KEYS,
    FORBIDDEN,
    RATE_LIMITED,
    UNAVAILABLE,
    INVALID_LIMIT,
    STOP_FIRST,
    CONNECT_FIRST,
    KEY_UNREADABLE,
    STALE_CHANGE,
}

package xyz.robinjoon.tosstrading.trading.application.model

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

class TossKeys(
    val clientId: String,
    val clientSecret: String,
) {
    override fun toString(): String = "TossKeys(***)"
}

data class MarketSession(
    val date: LocalDate,
    val open: Instant,
    val close: Instant,
)

data class MarketCalendar(
    val today: MarketSession?,
    val previous: MarketSession?,
    val next: MarketSession?,
)

data class MinuteCandle(
    val end: Instant,
    val open: BigDecimal,
    val close: BigDecimal,
    val volume: BigDecimal,
)

data class QuoteLevel(
    val price: BigDecimal,
    val size: BigDecimal,
)

data class MarketQuote(
    val at: Instant?,
    val ask: QuoteLevel?,
    val bid: QuoteLevel?,
)

enum class MarketFailure {
    AUTHENTICATION,
    FORBIDDEN,
    RATE_LIMITED,
    UNAVAILABLE,
    INVALID_RESPONSE,
}

class MarketDataException(
    val reason: MarketFailure,
) : RuntimeException(reason.name)

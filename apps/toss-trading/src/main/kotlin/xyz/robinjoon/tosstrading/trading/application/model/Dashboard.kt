package xyz.robinjoon.tosstrading.trading.application.model

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

class Dashboard(
    val operation: OperationView,
    val balance: BalanceView,
    val signal: SignalView?,
    val book: BookView?,
    events: List<TradingEvent>,
) {
    val events: List<TradingEvent> = java.util.List.copyOf(events)
}

data class OperationView(
    val connectedAt: Instant?,
    val running: Boolean,
    val limit: BigDecimal,
    val lastCheckAt: Instant?,
    val nextCheckAt: Instant?,
    val status: String,
)

data class BalanceView(
    val cash: BigDecimal,
    val realizedProfit: BigDecimal,
    val lastEntryDate: LocalDate?,
    val holding: HoldingView?,
)

data class HoldingView(
    val quantity: Int,
    val price: BigDecimal,
    val cost: BigDecimal,
    val acquiredAt: Instant,
    val stopPrice: BigDecimal,
    val exitPending: Boolean,
)

data class SignalView(
    val date: LocalDate,
    val previousClose: BigDecimal,
    val opening: BigDecimal,
    val firstClose: BigDecimal,
)

data class BookView(
    val at: Instant?,
    val ask: QuoteLevel?,
    val bid: QuoteLevel?,
)

data class TradingEvent(
    val at: Instant,
    val kind: String,
    val description: String,
    val fill: FillView?,
    val book: BookView?,
    val signal: SignalView?,
)

data class FillView(
    val quantity: Int,
    val price: BigDecimal,
    val fees: BigDecimal,
    val profit: BigDecimal?,
)

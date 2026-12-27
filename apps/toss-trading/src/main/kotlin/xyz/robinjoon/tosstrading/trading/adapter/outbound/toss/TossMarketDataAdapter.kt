package xyz.robinjoon.tosstrading.trading.adapter.outbound.toss

import xyz.robinjoon.tosstrading.trading.application.model.MarketCalendar
import xyz.robinjoon.tosstrading.trading.application.model.MarketQuote
import xyz.robinjoon.tosstrading.trading.application.model.MinuteCandle
import xyz.robinjoon.tosstrading.trading.application.model.TossKeys
import xyz.robinjoon.tosstrading.trading.application.port.output.MarketDataGateway
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

class TossMarketDataAdapter internal constructor(
    private val clock: Clock,
    private val http: TossHttp,
) : MarketDataGateway,
    AutoCloseable {
    constructor(clock: Clock) : this(clock, TossHttp())

    private val tokens = TossTokens(clock, http)

    override fun verify(keys: TossKeys) {
        minutes(keys, "SOXX", clock.instant(), 1)
        quote(keys, "SOXL")
    }

    override fun calendar(
        keys: TossKeys,
        date: LocalDate,
    ): MarketCalendar = tokens.get(keys, "market-calendar/US?date=$date").calendar(date)

    override fun minutes(
        keys: TossKeys,
        symbol: String,
        through: Instant,
        count: Int,
    ): List<MinuteCandle> {
        require(symbol == "SOXX" || symbol == "SOXL")
        require(count in 1..200)
        val end = minOf(through, clock.instant()).truncatedTo(ChronoUnit.MINUTES)
        val before = encoded(end.toString())
        val path = "candles?symbol=$symbol&interval=1m&count=$count&adjusted=true&before=$before"
        return tokens.get(keys, path).candles(end, count)
    }

    override fun quote(
        keys: TossKeys,
        symbol: String,
    ): MarketQuote {
        require(symbol == "SOXX" || symbol == "SOXL")
        return tokens.get(keys, "orderbook?symbol=$symbol").quote()
    }

    override fun close() {
        http.close()
    }
}

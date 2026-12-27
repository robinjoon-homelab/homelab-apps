package xyz.robinjoon.tosstrading.trading.adapter.outbound.toss

import tools.jackson.databind.JsonNode
import xyz.robinjoon.tosstrading.trading.application.model.MarketCalendar
import xyz.robinjoon.tosstrading.trading.application.model.MarketFailure
import xyz.robinjoon.tosstrading.trading.application.model.MarketQuote
import xyz.robinjoon.tosstrading.trading.application.model.MarketSession
import xyz.robinjoon.tosstrading.trading.application.model.MinuteCandle
import xyz.robinjoon.tosstrading.trading.application.model.QuoteLevel
import java.math.BigDecimal
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

private val newYork = ZoneId.of("America/New_York")
private val decimalFormat = Regex("[0-9]+(?:\\.[0-9]+)?")

internal fun JsonNode.calendar(date: LocalDate): MarketCalendar =
    dates {
        val today = path("today").session { it == date }
        val previous = path("previousBusinessDay").session { it < date }
        val next = path("nextBusinessDay").session { it > date }
        MarketCalendar(today, previous, next)
    }

private fun JsonNode.session(expected: (LocalDate) -> Boolean): MarketSession? {
    val date = LocalDate.parse(text("date"))
    if (!expected(date)) invalidResponse()
    val regular = get("regularMarket") ?: invalidResponse()
    if (regular.isNull) return null
    val open = Instant.parse(regular.text("startTime"))
    val close = Instant.parse(regular.text("endTime"))
    if (open >= close || open.atZone(newYork).toLocalDate() != date || close.atZone(newYork).toLocalDate() != date) {
        invalidResponse()
    }
    return MarketSession(date, open, close)
}

internal fun JsonNode.candles(
    through: Instant,
    count: Int,
): List<MinuteCandle> =
    dates {
        val rows = array("candles")
        if (rows.size() > count) invalidResponse()
        val candles = rows.asIterable().map { it.candle(through) }.sortedBy { it.end }
        if (candles.distinctBy { it.end }.size != candles.size) invalidResponse()
        java.util.List.copyOf(candles)
    }

private fun JsonNode.candle(through: Instant): MinuteCandle {
    if (text("currency") != "USD") invalidResponse()
    val end = Instant.parse(text("timestamp"))
    if (end > through || end != end.truncatedTo(ChronoUnit.MINUTES)) invalidResponse()
    val open = amount("openPrice")
    val close = amount("closePrice")
    val low = amount("lowPrice")
    val high = amount("highPrice")
    if (open !in low..high || close !in low..high) invalidResponse()
    return MinuteCandle(end, open, close, amount("volume", allowZero = true))
}

internal fun JsonNode.quote(): MarketQuote =
    dates {
        if (text("currency") != "USD") invalidResponse()
        val at = if (hasNonNull("timestamp")) Instant.parse(text("timestamp")) else null
        val ask = levels("asks").minByOrNull { it.price }
        val bid = levels("bids").maxByOrNull { it.price }
        MarketQuote(at, ask, bid)
    }

private fun JsonNode.levels(name: String): List<QuoteLevel> =
    array(name).asIterable().map { QuoteLevel(it.amount("price"), it.amount("volume", allowZero = true)) }

private fun JsonNode.amount(
    name: String,
    allowZero: Boolean = false,
): BigDecimal {
    val value = text(name)
    if (value.length > 30 || !decimalFormat.matches(value)) invalidResponse()
    val amount = value.toBigDecimal()
    if (!allowZero && amount.signum() == 0) invalidResponse()
    return amount
}

private fun JsonNode.array(name: String): JsonNode = get(name)?.takeIf { it.isArray } ?: invalidResponse()

internal fun JsonNode.text(name: String): String = get(name)?.takeIf { it.isString }?.stringValue() ?: invalidResponse()

private inline fun <T> dates(parse: () -> T): T =
    try {
        parse()
    } catch (failure: DateTimeException) {
        throw sanitizedFailure(MarketFailure.INVALID_RESPONSE, failure)
    }

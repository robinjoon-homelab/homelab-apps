package xyz.robinjoon.tosstrading.trading.domain.account

import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId

private val newYork = ZoneId.of("America/New_York")

data class RegularSession(
    val open: Instant,
    val close: Instant,
) {
    val date = open.atZone(newYork).toLocalDate()
    val signalAt: Instant = open.plusSeconds(900)
    val entryDeadline: Instant = signalAt.plusSeconds(60)
    val exitAt: Instant = close.minusSeconds(900)

    init {
        require(close > open && close.atZone(newYork).toLocalDate() == date)
    }

    fun acceptsEntry(now: Instant): Boolean = now >= signalAt && now < entryDeadline && now < exitAt

    fun completedThrough(now: Instant): Instant {
        require(now >= open && now < close)
        return open.plusSeconds((now.epochSecond - open.epochSecond) / 300 * 300)
    }
}

data class GapSignal(
    val previousClose: BigDecimal,
    val opening: BigDecimal,
    val firstClose: BigDecimal,
) {
    init {
        require(previousClose.signum() > 0 && opening.signum() > 0 && firstClose.signum() > 0)
    }

    fun qualifies(): Boolean = opening >= previousClose * BigDecimal("1.01") && firstClose > opening
}

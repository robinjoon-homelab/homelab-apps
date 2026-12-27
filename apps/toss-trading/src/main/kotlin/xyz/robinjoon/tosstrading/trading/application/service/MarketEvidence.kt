package xyz.robinjoon.tosstrading.trading.application.service

import xyz.robinjoon.tosstrading.trading.application.model.BookView
import xyz.robinjoon.tosstrading.trading.application.model.FillView
import xyz.robinjoon.tosstrading.trading.application.model.MarketQuote
import xyz.robinjoon.tosstrading.trading.application.model.MinuteCandle
import xyz.robinjoon.tosstrading.trading.application.model.SignalView
import xyz.robinjoon.tosstrading.trading.application.model.TossKeys
import xyz.robinjoon.tosstrading.trading.application.port.output.MarketDataGateway
import xyz.robinjoon.tosstrading.trading.domain.account.GapSignal
import xyz.robinjoon.tosstrading.trading.domain.account.MarketDepth
import xyz.robinjoon.tosstrading.trading.domain.account.PaperFill
import xyz.robinjoon.tosstrading.trading.domain.account.PriceLevel
import xyz.robinjoon.tosstrading.trading.domain.account.RegularSession
import java.time.Instant

internal class MarketEvidence(
    private val market: MarketDataGateway,
    private val keys: TossKeys,
) {
    fun signal(
        session: RegularSession,
        previousCloseAt: Instant?,
    ): SignalView? {
        if (previousCloseAt == null) return null
        val previous = complete("SOXX", previousCloseAt, 5) ?: return null
        val opening = complete("SOXX", session.signalAt, 15) ?: return null
        return SignalView(session.date, previous.last().close, opening.first().open, opening.last().close)
    }

    fun quote(): MarketQuote = market.quote(keys, "SOXL")

    // 재시작으로 판단을 놓쳤으면 최대 200분씩 나누어 미확인 종가를 순서대로 복구한다.
    fun completedBars(
        after: Instant,
        through: Instant,
    ): Sequence<MinuteCandle> =
        sequence {
            var start = after
            while (start < through) {
                val end = minOf(through, start.plusSeconds(200 * 60L))
                yieldAll(page(start, end))
                start = end
            }
        }

    private fun page(
        after: Instant,
        until: Instant,
    ): List<MinuteCandle> {
        val minutes = ((until.epochSecond - after.epochSecond) / 60).toInt()
        val candles = market.minutes(keys, "SOXL", until, minutes)
        val byEnd = candles.associateBy { it.end }
        return (1..minutes / 5).mapNotNull { index ->
            val end = after.plusSeconds(index * 300L)
            val complete = (0L..4L).all { byEnd[end.minusSeconds(it * 60)]?.volume?.signum() == 1 }
            byEnd[end].takeIf { complete }
        }
    }

    private fun complete(
        symbol: String,
        through: Instant,
        count: Int,
    ): List<MinuteCandle>? {
        val candles = market.minutes(keys, symbol, through, count)
        if (candles.size != count) return null
        val aligned =
            candles.withIndex().all { (index, bar) ->
                bar.end == through.minusSeconds((count - index - 1) * 60L) && bar.volume.signum() > 0
            }
        return if (aligned) candles else null
    }
}

internal fun MarketQuote.view() = BookView(at, ask, bid)

internal fun MarketQuote.depth() = MarketDepth(at, ask?.let { PriceLevel(it.price, it.size) }, bid?.let { PriceLevel(it.price, it.size) })

internal fun SignalView.signal() = GapSignal(previousClose, opening, firstClose)

internal fun PaperFill.view() = FillView(quantity, price, fees, profit)

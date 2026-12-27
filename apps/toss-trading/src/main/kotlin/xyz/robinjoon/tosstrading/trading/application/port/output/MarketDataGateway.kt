package xyz.robinjoon.tosstrading.trading.application.port.output

import xyz.robinjoon.tosstrading.trading.application.model.MarketCalendar
import xyz.robinjoon.tosstrading.trading.application.model.MarketQuote
import xyz.robinjoon.tosstrading.trading.application.model.MinuteCandle
import xyz.robinjoon.tosstrading.trading.application.model.TossKeys
import java.time.Instant
import java.time.LocalDate

interface MarketDataGateway {
    fun verify(keys: TossKeys)

    fun calendar(
        keys: TossKeys,
        date: LocalDate,
    ): MarketCalendar

    // through를 포함해 그 시각까지 끝난 봉을 오래된 순으로 반환한다.
    fun minutes(
        keys: TossKeys,
        symbol: String,
        through: Instant,
        count: Int,
    ): List<MinuteCandle>

    fun quote(
        keys: TossKeys,
        symbol: String,
    ): MarketQuote
}

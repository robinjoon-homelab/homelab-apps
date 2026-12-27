package xyz.robinjoon.tosstrading.trading.adapter.inbound.web

import xyz.robinjoon.tosstrading.trading.application.model.Dashboard
import xyz.robinjoon.tosstrading.trading.application.model.QuoteLevel
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val easternTime = DateTimeFormatter.ofPattern("uuuu.MM.dd HH:mm:ss").withZone(ZoneId.of("America/New_York"))

class DashboardView(
    dashboard: Dashboard,
) {
    val operation = dashboard.operation
    val running = operation.running
    val connected = operation.connectedAt != null
    val limit = operation.limit.toPlainString()
    val balance = dashboard.balance
    val holding = balance.holding
    val signal = dashboard.signal
    val book = dashboard.book
    val events = dashboard.events

    fun time(instant: Instant?): String = instant?.let(easternTime::format) ?: "기록 없음"

    // 소수점 이하 센트보다 세밀한 호가와 손절 기준을 반올림하지 않는다.
    fun dollars(value: BigDecimal): String {
        val places = value.stripTrailingZeros().scale().coerceAtLeast(2)
        val amount = "%,.${places}f".format(Locale.US, value.abs())
        return if (value.signum() < 0) "-$$amount" else "$$amount"
    }

    fun profit(value: BigDecimal): String = if (value.signum() > 0) "+${dollars(value)}" else dollars(value)

    fun quote(level: QuoteLevel?): String =
        if (level == null) "호가 없음" else "${dollars(level.price)} · ${level.size.stripTrailingZeros().toPlainString()}주"
}

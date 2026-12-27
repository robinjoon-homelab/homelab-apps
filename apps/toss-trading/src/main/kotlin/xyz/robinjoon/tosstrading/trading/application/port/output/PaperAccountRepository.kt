package xyz.robinjoon.tosstrading.trading.application.port.output

import xyz.robinjoon.tosstrading.trading.application.model.AccountSnapshot
import xyz.robinjoon.tosstrading.trading.application.model.TradingEvent
import java.time.Instant

interface PaperAccountRepository {
    fun read(): AccountSnapshot

    fun lock(): AccountSnapshot

    fun claim(
        now: Instant,
        retryAfter: Instant,
    ): AccountSnapshot?

    fun save(
        snapshot: AccountSnapshot,
        event: TradingEvent?,
    ): Boolean

    fun history(throughRevision: Long): List<TradingEvent>
}

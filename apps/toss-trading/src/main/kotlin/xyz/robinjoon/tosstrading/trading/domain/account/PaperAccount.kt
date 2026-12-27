package xyz.robinjoon.tosstrading.trading.domain.account

import xyz.robinjoon.tosstrading.domain.AggregateRoot
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class Balance(
    val cash: BigDecimal,
    val holding: Position?,
    val lastEntryDate: LocalDate?,
) {
    init {
        require(cash.signum() >= 0)
        if (holding != null) require(holding.acquiredAt.atZone(ZoneId.of("America/New_York")).toLocalDate() == lastEntryDate)
    }
}

enum class Unfilled {
    CLOSED,
    SIGNAL,
    MISSING,
    TIMING,
    DEPTH,
    SPREAD,
    BUDGET,
}

data class Execution(
    val account: PaperAccount,
    val fill: PaperFill?,
    val reason: Unfilled? = null,
) {
    init {
        require((fill == null) != (reason == null))
    }
}

@AggregateRoot
@ConsistentCopyVisibility
data class PaperAccount private constructor(
    val balance: Balance,
    val limit: BigDecimal,
    val running: Boolean,
    val decidedOn: LocalDate?,
) {
    init {
        require(validLimit(limit))
        val entered = balance.lastEntryDate
        if (entered != null) require(decidedOn != null && decidedOn >= entered)
    }

    val holding: Position? get() = balance.holding
    val realized: BigDecimal get() = balance.cash + (holding?.cost ?: BigDecimal.ZERO) - initialCash

    fun changeLimit(value: BigDecimal): PaperAccount {
        check(!running)
        return copy(limit = value)
    }

    fun start(): PaperAccount = copy(running = true)

    fun stop(): PaperAccount = copy(running = false)

    fun undecided(date: LocalDate): Boolean = decidedOn == null || decidedOn < date

    fun skip(date: LocalDate): PaperAccount {
        check(running && holding == null && undecided(date))
        return copy(decidedOn = date)
    }

    fun buy(
        session: RegularSession,
        signal: GapSignal,
        depth: MarketDepth,
        now: Instant,
    ): Execution {
        val skipped = skip(session.date)
        if (!session.acceptsEntry(now)) return Execution(skipped, null, Unfilled.CLOSED)
        if (!signal.qualifies()) return Execution(skipped, null, Unfilled.SIGNAL)
        depth.issue(session.signalAt, now)?.let { return Execution(skipped, null, it) }
        val ask = checkNotNull(depth.ask)
        val fill = PaperFill.purchase(balance.cash.min(limit), ask) ?: return Execution(skipped, null, Unfilled.BUDGET)
        if (ask.size < fill.quantity.toBigDecimal()) return Execution(skipped, null, Unfilled.DEPTH)
        val cost = fill.gross + fill.fees
        val position = Position(fill.quantity, fill.price, cost, now, session.signalAt)
        return Execution(skipped.copy(balance = Balance(balance.cash - cost, position, session.date)), fill)
    }

    fun checkStop(
        end: Instant,
        close: BigDecimal,
    ): PaperAccount {
        val position = checkNotNull(holding)
        check(running && position.exit == null)
        val elapsed = end.epochSecond - position.checkedThrough.epochSecond
        require(elapsed >= 300 && elapsed % 300 == 0L && end.nano == position.checkedThrough.nano && close.signum() > 0)
        val reason = if (close <= position.stopPrice()) ExitReason.STOP else null
        return update(position.copy(checkedThrough = end, exit = reason))
    }

    fun requestExit(
        session: RegularSession,
        now: Instant,
    ): PaperAccount {
        val position = checkNotNull(holding)
        check(running && now >= session.open)
        val reason =
            when {
                position.exit != null -> position.exit
                session.date > checkNotNull(balance.lastEntryDate) -> ExitReason.OVERNIGHT
                now >= session.exitAt -> ExitReason.CLOSE
                else -> null
            }
        return update(position.copy(exit = reason))
    }

    fun sell(
        session: RegularSession,
        depth: MarketDepth,
        now: Instant,
    ): Execution {
        val position = checkNotNull(holding)
        check(running && position.exit != null)
        val since =
            when (position.exit) {
                ExitReason.STOP -> position.checkedThrough
                ExitReason.CLOSE -> if (session.date == balance.lastEntryDate) session.exitAt else session.open
                ExitReason.OVERNIGHT -> session.open
            }
        if (now >= session.close || now < session.open) return Execution(this, null, Unfilled.CLOSED)
        depth.issue(maxOf(since, session.open), now)?.let { return Execution(this, null, it) }
        val fill = PaperFill.sale(position, checkNotNull(depth.bid)) ?: return Execution(this, null, Unfilled.DEPTH)
        val cash = balance.cash + fill.gross - fill.fees
        if (cash.signum() < 0) return Execution(this, null, Unfilled.BUDGET)
        val sold = copy(balance = balance.copy(cash = cash, holding = null), decidedOn = session.date)
        return Execution(sold, fill)
    }

    private fun update(position: Position): PaperAccount = copy(balance = balance.copy(holding = position))

    companion object {
        val initialCash = BigDecimal("1000.00")
        val maxLimit = BigDecimal("300.00")

        fun validLimit(value: BigDecimal): Boolean = value >= BigDecimal("0.01") && value <= maxLimit && value.scale() in 0..2

        fun create(): PaperAccount = PaperAccount(Balance(initialCash, null, null), maxLimit, false, null)

        fun restore(
            balance: Balance,
            limit: BigDecimal,
            running: Boolean,
            decidedOn: LocalDate?,
        ): PaperAccount = PaperAccount(balance, limit, running, decidedOn)
    }
}

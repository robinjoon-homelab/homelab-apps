package xyz.robinjoon.tosstrading.trading.application.service

import xyz.robinjoon.tosstrading.trading.application.model.MarketDataException
import xyz.robinjoon.tosstrading.trading.application.model.MinuteCandle
import xyz.robinjoon.tosstrading.trading.application.model.SignalView
import xyz.robinjoon.tosstrading.trading.application.model.TradingEvent
import xyz.robinjoon.tosstrading.trading.domain.account.ExitReason
import xyz.robinjoon.tosstrading.trading.domain.account.PaperAccount
import xyz.robinjoon.tosstrading.trading.domain.account.RegularSession
import java.time.Clock
import java.time.Instant

internal class TradingDay(
    private val session: RegularSession,
    private val nextOpen: Instant,
    private val evidence: MarketEvidence,
    private val clock: Clock,
) {
    fun assess(
        account: PaperAccount,
        previousCloseAt: Instant?,
    ): MarketDecision {
        val now = clock.instant()
        return when {
            account.holding != null -> manage(account.requestExit(session, now), now)
            now >= session.close -> MarketDecision.status(account, now, nextOpen, "정규장이 끝났습니다. 다음 개장을 기다립니다.")
            !account.undecided(session.date) -> MarketDecision.status(account, now, nextOpen, "오늘의 매수 판단을 이미 마쳤습니다.")
            now < session.signalAt -> MarketDecision.status(account, now, session.signalAt, "개장 후 첫 15분봉을 기다립니다.")
            !session.acceptsEntry(now) -> MarketDecision.status(account.skip(session.date), now, nextOpen, "매수 판단 시간이 지나 오늘은 진입하지 않습니다.")
            else -> entry(account, previousCloseAt)
        }
    }

    private fun entry(
        account: PaperAccount,
        previousCloseAt: Instant?,
    ): MarketDecision {
        val signal = evidence.signal(session, previousCloseAt)
        val now = clock.instant()
        if (signal == null) {
            return MarketDecision.status(account, now, now.plusSeconds(5), "SOXX 분봉이 완성되지 않아 매수를 보류합니다.")
        }
        if (!signal.signal().qualifies()) {
            val skipped = TradingEvent(now, "매수 안 함", "SOXX의 갭 상승 또는 첫 15분 상승 조건을 충족하지 못했습니다.", null, null, signal)
            return MarketDecision(account.skip(session.date), nextOpen, skipped)
        }
        return buy(account, signal)
    }

    private fun buy(
        account: PaperAccount,
        signal: SignalView,
    ): MarketDecision {
        val quote =
            try {
                evidence.quote()
            } catch (failure: MarketDataException) {
                val message = "${failure.reason.message()}. SOXL 호가를 받지 못해 오늘은 매수하지 않습니다."
                val event = TradingEvent(clock.instant(), "매수 미체결", message, null, null, signal)
                return MarketDecision(account.skip(session.date), nextOpen, event)
            }
        val now = clock.instant()
        val execution = account.buy(session, signal.signal(), quote.depth(), now)
        val fill = execution.fill
        val event =
            when {
                fill == null -> TradingEvent(now, "매수 미체결", checkNotNull(execution.reason).message(), null, quote.view(), signal)
                else -> TradingEvent(now, "SOXL 매수", "SOXX 상승 조건을 충족해 매도 1호가로 가상 매수했습니다.", fill.view(), quote.view(), signal)
            }
        val next = if (fill == null) nextOpen else minOf(session.signalAt.plusSeconds(300), session.exitAt)
        return MarketDecision(execution.account, next, event)
    }

    private fun manage(
        account: PaperAccount,
        now: Instant,
    ): MarketDecision {
        if (now >= session.close) {
            return MarketDecision.status(account, now, nextOpen, "정규장이 끝나 미체결 수량을 다음 정규장으로 이월합니다.")
        }
        val position = checkNotNull(account.holding)
        if (position.exit != null) return sell(account, position.exit)
        val through = session.completedThrough(now)
        if (through <= position.checkedThrough) return holding(account, now, "다음 SOXL 5분봉을 기다립니다.")
        return try {
            reviewBars(account, evidence.completedBars(position.checkedThrough, through))
        } catch (failure: MarketDataException) {
            val failed = MarketDecision.unavailable(account, clock.instant(), failure.reason)
            failed.copy(next = minOf(checkNotNull(failed.next), session.exitAt))
        }
    }

    private fun reviewBars(
        account: PaperAccount,
        bars: Sequence<MinuteCandle>,
    ): MarketDecision {
        var checked = account
        var gap = false
        var status = "SOXL 5분봉 확인 중입니다."
        for (bar in bars) {
            gap = gap || bar.end != checkNotNull(checked.holding).checkedThrough.plusSeconds(300)
            checked = checked.checkStop(bar.end, bar.close)
            val warning = if (gap) "누락 구간은 손절을 판단할 수 없습니다. " else ""
            status = "${warning}SOXL 5분봉 종가 ${bar.close.toPlainString()}달러입니다."
            if (checked.holding?.exit == ExitReason.STOP) return sell(checked, ExitReason.STOP, status)
        }
        return holding(checked, clock.instant(), status)
    }

    private fun holding(
        account: PaperAccount,
        now: Instant,
        status: String,
    ): MarketDecision {
        val next = checkNotNull(account.holding).checkedThrough.plusSeconds(300)
        if (now >= session.exitAt) return manage(account.requestExit(session, now), now)
        if (next <= now) return MarketDecision.status(account, now, minOf(now.plusSeconds(10), session.exitAt), "SOXL 5분봉을 다시 확인합니다.")
        return MarketDecision.status(account, now, minOf(next, session.exitAt), status)
    }

    private fun sell(
        account: PaperAccount,
        reason: ExitReason,
        status: String = "",
    ): MarketDecision {
        val quote =
            try {
                evidence.quote()
            } catch (failure: MarketDataException) {
                return MarketDecision.unavailable(account, clock.instant(), failure.reason)
            }
        val now = clock.instant()
        val execution = account.sell(session, quote.depth(), now)
        val trigger =
            when (reason) {
                ExitReason.STOP -> "손절 조건 충족"
                ExitReason.CLOSE -> "폐장 15분 전 청산"
                ExitReason.OVERNIGHT -> "전일 이월 수량 청산"
            }
        val fill = execution.fill
        val action = if (fill == null) "${checkNotNull(execution.reason).message()} 매도 대기 중입니다." else "매수 1호가로 가상 매도했습니다."
        val kind = if (fill == null) "매도 미체결" else "SOXL 매도"
        val event = TradingEvent(now, kind, "$status $trigger. $action".trim(), fill?.view(), quote.view(), null)
        val next = if (fill == null && now < session.close) minOf(now.plusSeconds(30), session.close) else nextOpen
        return MarketDecision(execution.account, next, event)
    }
}

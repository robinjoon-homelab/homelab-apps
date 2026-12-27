package xyz.robinjoon.tosstrading.trading.application.service

import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import xyz.robinjoon.tosstrading.trading.application.model.MarketDataException
import xyz.robinjoon.tosstrading.trading.application.model.MarketFailure
import xyz.robinjoon.tosstrading.trading.application.model.MarketQuote
import xyz.robinjoon.tosstrading.trading.application.model.MinuteCandle
import xyz.robinjoon.tosstrading.trading.application.model.QuoteLevel
import xyz.robinjoon.tosstrading.trading.application.model.SignalView
import xyz.robinjoon.tosstrading.trading.application.model.TossKeys
import xyz.robinjoon.tosstrading.trading.application.port.output.MarketDataGateway
import xyz.robinjoon.tosstrading.trading.domain.account.ExitReason
import xyz.robinjoon.tosstrading.trading.domain.account.GapSignal
import xyz.robinjoon.tosstrading.trading.domain.account.PaperAccount
import xyz.robinjoon.tosstrading.trading.domain.account.RegularSession
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset.UTC

class TradingDayTest {
    private val market = mockk<MarketDataGateway>()
    private val keys = TossKeys("test", "synthetic")
    private val previous = Instant.parse("2026-11-25T21:00:00Z")
    private val session = RegularSession(Instant.parse("2026-11-27T14:30:00Z"), Instant.parse("2026-11-27T18:00:00Z"))
    private val next = Instant.parse("2026-11-30T14:30:00Z")
    private val active = PaperAccount.create().start()
    private val signalAt = session.signalAt
    private val firstStop = signalAt.plusSeconds(300)
    private val signal = GapSignal(decimal("100"), decimal("101"), decimal("102"))
    private val bought = active.buy(session, signal, quote(signalAt).depth(), signalAt).account

    @Test
    fun `개장 직후에는 15분을 기다리며 늦게 가동해 과거 기회를 소급하지 않는다`() {
        val waiting = evaluate(session.open)
        assertThat(waiting.account).isEqualTo(active)
        assertThat(waiting.next).isEqualTo(signalAt)
        val late = evaluate(signalAt.plusSeconds(60))
        assertThat(late.account.holding).isNull()
        assertThat(late.account.decidedOn).isEqualTo(session.date)
        assertThat(late.next).isEqualTo(next)
        assertThat(evaluate(session.close).account.holding).isNull()
    }

    @Test
    fun `직전 영업일 마지막 5분과 첫 15분의 SOXX로만 판단하고 SOXL 매도 호가와 양쪽 잔량을 남긴다`() {
        prepareSignal()
        val now = signalAt.plusSeconds(4)
        every { market.quote(keys, "SOXL") } returns quote(now)
        val result = evaluate(now)
        assertThat(result.event.signal).isEqualTo(SignalView(session.date, decimal("100"), decimal("101"), decimal("102")))
        assertThat(result.account.holding?.price).isEqualByComparingTo("50")
        assertThat(result.event.book).isEqualTo(quote(now).view())
        assertThat(result.event.fill?.quantity).isEqualTo(5)
        assertThat(result.next).isEqualTo(firstStop)
        assertThat(evaluate(now, result.account.stop().start()).event.fill).isNull()
    }

    @Test
    fun `전일 봉 누락 또는 분봉 시각 불일치는 보류하고 창이 닫히면 매수하지 않는다`() {
        assertThat(evaluate(signalAt, previousAt = null).account.decidedOn).isNull()
        prepareSignal()
        every { market.minutes(keys, "SOXX", signalAt, 15) } returns minutes(signalAt.minusSeconds(60), 15, "102")
        val incomplete = evaluate(signalAt)
        assertThat(incomplete.next).isEqualTo(signalAt.plusSeconds(5))
        assertThat(incomplete.account.decidedOn).isNull()
        every { market.minutes(keys, "SOXX", previous, 5) } returns minutes(previous, 4, "100")
        assertThat(evaluate(signalAt).account.holding).isNull()
        assertThat(evaluate(session.entryDeadline).account.decidedOn).isEqualTo(session.date)
    }

    @Test
    fun `갭이 모자라면 신호를 기록하고 다음 개장으로 넘긴다`() {
        prepareSignal()
        every { market.minutes(keys, "SOXX", previous, 5) } returns minutes(previous, 5, "101")
        val result = evaluate(signalAt)
        assertThat(result.account.holding).isNull()
        assertThat(result.event.kind).isEqualTo("매수 안 함")
        assertThat(result.event.signal?.previousClose).isEqualByComparingTo("101")
        assertThat(result.next).isEqualTo(next)
        assertThat(evaluate(signalAt.plusSeconds(10), result.account.stop().start()).event.fill).isNull()
    }

    @Test
    fun `시간이 지난 호가와 한도 부족과 잔량 부족을 별개로 표시한다`() {
        prepareSignal()
        every { market.quote(keys, "SOXL") } returns quote(signalAt)
        val expired = evaluate(signalAt.plusSeconds(11))
        assertThat(expired.event.description).contains("10초")
        val limited = evaluate(signalAt, active.stop().changeLimit(BigDecimal.TEN).start())
        assertThat(limited.event.description).contains("한도")
        val shallow = quote(signalAt).copy(ask = QuoteLevel(decimal("50"), BigDecimal.ONE))
        every { market.quote(keys, "SOXL") } returns shallow
        val insufficient = evaluate(signalAt)
        assertThat(insufficient.event.description).contains("잔량")
        for (result in listOf(expired, limited, insufficient)) {
            assertThat(result.event.fill).isNull()
            assertThat(result.event.book).isNotNull()
            assertThat(result.account.decidedOn).isEqualTo(session.date)
        }
    }

    @Test
    fun `매수 호가 접근 거절은 원인과 판단 근거를 남기고 당일 재시도하지 않는다`() {
        prepareSignal()
        every { market.quote(keys, "SOXL") } throws MarketDataException(MarketFailure.FORBIDDEN)
        val result = evaluate(signalAt)
        assertThat(result.account.decidedOn).isEqualTo(session.date)
        assertThat(result.event.signal).isNotNull()
        assertThat(result.event.description).contains("접근 거절")
        assertThat(result.next).isEqualTo(next)
    }

    @ParameterizedTest
    @ValueSource(ints = [0, 2, 4])
    fun `구간 중 한 분이라도 누락되면 5분봉을 확정하지 않고 복구된 봉을 재판단한다`(missing: Int) {
        val rows = minutes(firstStop, 5, "47")
        every { market.minutes(keys, "SOXL", firstStop, 5) } returns rows.filterIndexed { index, _ -> index != missing }
        val waiting = evaluate(firstStop.plusSeconds(1), bought)
        assertThat(waiting.account.holding?.checkedThrough).isEqualTo(signalAt)
        assertThat(waiting.event.fill).isNull()
        assertThat(waiting.next).isEqualTo(firstStop.plusSeconds(11))
        every { market.minutes(keys, "SOXL", firstStop, 5) } returns rows
        every { market.quote(keys, "SOXL") } returns quote(firstStop.plusSeconds(11))
        assertThat(evaluate(firstStop.plusSeconds(11), waiting.account).event.kind).isEqualTo("SOXL 매도")
    }

    @Test
    fun `첫 구간에 공백이 남아도 이후 완성된 손절 봉은 처리한다`() {
        val end = firstStop.plusSeconds(300)
        every { market.minutes(keys, "SOXL", end, 10) } returns minutes(end, 9, "47")
        every { market.quote(keys, "SOXL") } returns quote(end)
        val sold = evaluate(end, bought)
        assertThat(sold.event.description).contains("누락", "손절")
        assertThat(sold.account.holding).isNull()
    }

    @Test
    fun `재개 직전 첫 200분 데이터가 전부 누락돼도 그 다음 페이지의 손절을 확인한다`() {
        val fullSession = RegularSession(session.open, Instant.parse("2026-11-27T21:00:00Z"))
        val firstPageEnd = signalAt.plusSeconds(200 * 60L)
        val now = firstPageEnd.plusSeconds(300)
        every { market.minutes(keys, "SOXL", firstPageEnd, 200) } returns emptyList()
        every { market.minutes(keys, "SOXL", now, 5) } returns minutes(now, 5, "47")
        every { market.quote(keys, "SOXL") } returns quote(now)
        val day = TradingDay(fullSession, next, MarketEvidence(market, keys), Clock.fixed(now, UTC))
        val sold = day.assess(bought, previous)
        assertThat(sold.event.description).contains("누락", "손절")
        assertThat(sold.account.holding).isNull()
    }

    @Test
    fun `재시작으로 과거 손절을 발견해도 현재 호가로만 매도한다`() {
        val end = firstStop.plusSeconds(300)
        val resumed = end.plusSeconds(75)
        every { market.minutes(keys, "SOXL", end, 10) } returns minutes(firstStop, 5, "47") + minutes(end, 5, "55")
        every { market.quote(keys, "SOXL") } returns quote(resumed)
        val result = evaluate(resumed, bought.stop().start())
        assertThat(result.event.description).contains("손절", "47")
        assertThat(result.event.fill?.price).isEqualByComparingTo("49")
        assertThat(result.event.at).isEqualTo(resumed)
    }

    @Test
    fun `손절을 결정한 뒤 호가가 늦거나 요청이 실패해도 매도 사유를 저장한다`() {
        every { market.minutes(keys, "SOXL", firstStop, 5) } returns minutes(firstStop, 5, "48")
        every { market.quote(keys, "SOXL") } throws MarketDataException(MarketFailure.UNAVAILABLE)
        val pending = evaluate(firstStop, bought)
        assertThat(pending.account.holding?.exit).isEqualTo(ExitReason.STOP)
        val retriedAt = requireNotNull(pending.next)
        every { market.quote(keys, "SOXL") } returns quote(firstStop)
        val stale = evaluate(retriedAt, pending.account)
        assertThat(stale.account.holding?.exit).isEqualTo(ExitReason.STOP)
        assertThat(stale.event.kind).isEqualTo("매도 미체결")
        val now = requireNotNull(stale.next)
        every { market.quote(keys, "SOXL") } returns quote(now)
        assertThat(evaluate(now, stale.account).account.holding).isNull()
    }

    @Test
    fun `SOXL 분봉 오류가 조기 폐장 15분 전 매도를 늦추지 않는다`() {
        val at = session.exitAt
        every { market.minutes(keys, "SOXL", any(), any()) } throws MarketDataException(MarketFailure.FORBIDDEN)
        val blocked = evaluate(at.minusSeconds(5), bought)
        assertThat(blocked.next).isEqualTo(Instant.parse("2026-11-27T17:45:00Z"))
        every { market.quote(keys, "SOXL") } returns quote(at)
        val sold = evaluate(at, blocked.account)
        assertThat(sold.event.description).contains("폐장 15분 전")
        assertThat(sold.account.holding).isNull()
    }

    @Test
    fun `마감 뒤에 재가동하면 거래하지 않고 다음 영업일 시가 이후의 호가만 쓴다`() {
        val close = evaluate(session.close, bought)
        assertThat(close.event.fill).isNull()
        assertThat(close.next).isEqualTo(next)
        val nextSession = RegularSession(next, next.plusSeconds(23400))
        every { market.quote(keys, "SOXL") } returns quote(next)
        val day = TradingDay(nextSession, next.plusSeconds(86400), MarketEvidence(market, keys), Clock.fixed(next, UTC))
        val result = day.assess(close.account, session.close)
        assertThat(result.event.fill?.quantity).isEqualTo(5)
        assertThat(result.account.decidedOn).isEqualTo(nextSession.date)
    }

    private fun prepareSignal() {
        every { market.minutes(keys, "SOXX", previous, 5) } returns minutes(previous, 5, "100")
        every { market.minutes(keys, "SOXX", signalAt, 15) } returns minutes(signalAt, 15, "102")
    }

    private fun evaluate(
        now: Instant,
        account: PaperAccount = active,
        previousAt: Instant? = previous,
    ) = TradingDay(session, next, MarketEvidence(market, keys), Clock.fixed(now, UTC)).assess(account, previousAt)

    private fun minutes(
        end: Instant,
        count: Int,
        close: String,
    ) = List(count) { MinuteCandle(end.minusSeconds((count - 1 - it) * 60L), decimal("101"), decimal(close), BigDecimal.TEN) }

    private fun quote(at: Instant) = MarketQuote(at, QuoteLevel(decimal("50"), BigDecimal.TEN), QuoteLevel(decimal("49"), BigDecimal.TEN))

    private fun decimal(value: String) = value.toBigDecimal()
}

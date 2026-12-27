package xyz.robinjoon.tosstrading.trading.domain.account

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import java.time.Instant

class PaperAccountTest {
    private val session = RegularSession(Instant.parse("2026-07-01T13:30:00Z"), Instant.parse("2026-07-01T20:00:00Z"))
    private val signal = GapSignal("100".toBigDecimal(), "101".toBigDecimal(), "101.01".toBigDecimal())
    private val now = session.signalAt.plusSeconds(3)
    private val depth = MarketDepth(now, level("50.00"), level("49.90"))
    private val active = PaperAccount.create().start()

    @ParameterizedTest
    @CsvSource("100.999,101.5,false", "101,101,false", "101,100.99,false", "101,101.0001,true", "110,111,true")
    fun `갭 1퍼센트는 포함하고 첫 15분의 보합은 거른다`(
        opening: BigDecimal,
        firstClose: BigDecimal,
        qualifies: Boolean,
    ) {
        val result = active.buy(session, signal.copy(opening = opening, firstClose = firstClose), depth, now)
        assertThat(result.fill != null).isEqualTo(qualifies)
        assertThat(result.account.decidedOn).isEqualTo(session.date)
    }

    @Test
    fun `잔고와 한도가 충분해도 수수료를 포함해 300달러 안의 정수 수량만 채운다`() {
        val initial = PaperAccount.create()
        assertThat(initial.running).isFalse()
        assertThat(initial.balance.cash).isEqualByComparingTo("1000.00")
        assertThat(initial.limit).isEqualByComparingTo("300.00")
        assertThrows<IllegalStateException> { initial.buy(session, signal, depth, now) }
        val bought = active.buy(session, signal, depth, now)
        val position = requireNotNull(bought.account.holding)
        assertThat(position.quantity).isEqualTo(5)
        assertThat(position.cost).isEqualByComparingTo("250.25")
        assertThat(position.stopPrice()).isEqualByComparingTo("48")
        assertThat(bought.account.balance.cash).isEqualByComparingTo("749.75")
        assertThat(bought.account.realized).isEqualByComparingTo("0")
        assertThrows<IllegalStateException> { bought.account.buy(session, signal, depth, now) }
    }

    @ParameterizedTest
    @CsvSource("10,10,1,0", "10.01,10.01,0,0", "10.02,10.01,1,0.01", "99.99,50,1,0.05", "300,299.71,1,0.29", "300,299.72,0,0")
    fun `수수료 면제와 절사가 적용되는 경계에서도 한도와 가용 현금을 지킨다`(
        budget: BigDecimal,
        price: BigDecimal,
        quantity: Int,
        fees: BigDecimal,
    ) {
        val balance = Balance(budget, null, null)
        val account = PaperAccount.restore(balance, PaperAccount.maxLimit, true, null)
        val book = depth.copy(ask = PriceLevel(price, BigDecimal.TEN), bid = level("9.99"))
        val result = account.buy(session, signal, book, now)
        assertThat(result.fill?.quantity ?: 0).isEqualTo(quantity)
        assertThat(result.fill?.fees ?: BigDecimal.ZERO).isEqualByComparingTo(fees)
        assertThat(result.account.balance.cash).isNotNegative()
    }

    @Test
    fun `낮춰 정한 한도와 보유분은 정지와 재시작에도 보존한다`() {
        val lower = PaperAccount.create().changeLimit("100".toBigDecimal()).start()
        assertThrows<IllegalStateException> { lower.changeLimit(BigDecimal.ONE) }
        val stopped = lower.buy(session, signal, depth, now).account.stop()
        assertThat(stopped.holding?.quantity).isEqualTo(1)
        assertThat(stopped.balance.cash).isEqualByComparingTo("949.95")
        assertThat(stopped.start().undecided(session.date)).isFalse()
        assertThrows<IllegalStateException> { stopped.requestExit(session, session.exitAt) }
    }

    @ParameterizedTest
    @ValueSource(strings = ["-1", "0", "0.001", "300.01", "1000.00"])
    fun `0점01에서 300달러 이외 한도를 거부한다`(limit: String) {
        assertThrows<IllegalArgumentException> { PaperAccount.create().changeLimit(limit.toBigDecimal()) }
        assertThrows<IllegalArgumentException> { PaperAccount.restore(active.balance, limit.toBigDecimal(), false, null) }
    }

    @Test
    fun `호가가 없거나 뒤집혔거나 수량이 모자라면 오늘 다시 매수하지 않는다`() {
        val invalid =
            listOf(
                depth.copy(at = null),
                depth.copy(at = now.plusMillis(1)),
                depth.copy(at = session.signalAt.minusMillis(1)),
                depth.copy(ask = null),
                depth.copy(bid = null),
                depth.copy(bid = depth.ask),
                depth.copy(bid = level("51")),
                depth.copy(ask = PriceLevel("50".toBigDecimal(), "4.99".toBigDecimal())),
            )
        for (book in invalid) {
            val result = active.buy(session, signal, book, now)
            assertThat(result.fill).isNull()
            assertThat(result.account.balance).isEqualTo(active.balance)
            assertThrows<IllegalStateException> {
                result.account
                    .stop()
                    .start()
                    .buy(session, signal, depth, now)
            }
        }
    }

    @Test
    fun `호가 유효 시간은 10초까지고 다음 분에 넘어간 매수나 장중 뒤늦은 진입은 거절한다`() {
        assertThat(active.buy(session, signal, depth, now.plusSeconds(10)).fill).isNotNull()
        assertThat(active.buy(session, signal, depth, now.plusMillis(10001)).fill).isNull()
        for (at in listOf(session.signalAt.minusSeconds(1), session.entryDeadline, session.exitAt, session.close)) {
            assertThat(active.buy(session, signal, depth.copy(at = at), at).fill).isNull()
        }
    }

    @Test
    fun `손절선 위에서는 수익이 커도 보유하고 정확히 4퍼센트 하락한 종가에 매도를 결정한다`() {
        val bought = active.buy(session, signal, depth, now).account
        val afterGain = bought.checkStop(session.signalAt.plusSeconds(300), "120".toBigDecimal())
        val near = afterGain.checkStop(session.signalAt.plusSeconds(600), "48.0001".toBigDecimal())
        assertThat(near.holding?.exit).isNull()
        assertThrows<IllegalStateException> { near.sell(session, depth, now) }
        val trigger = session.signalAt.plusSeconds(900)
        val pending = near.checkStop(trigger, "48".toBigDecimal())
        assertThat(pending.holding?.exit).isEqualTo(ExitReason.STOP)
        assertThrows<IllegalStateException> { pending.checkStop(trigger.plusSeconds(300), "55".toBigDecimal()) }
        assertThat(pending.sell(session, depth.copy(at = trigger.minusMillis(1)), trigger).fill).isNull()
        val executed = pending.sell(session, depth.copy(at = trigger, bid = level("47.90")), trigger)
        assertThat(executed.fill?.fees).isEqualByComparingTo("0.24")
        assertThat(executed.fill?.profit).isEqualByComparingTo("-10.99")
        assertThat(executed.account.realized).isEqualByComparingTo("-10.99")
        assertThat(executed.account.balance.cash).isEqualByComparingTo("989.01")
        assertThat(executed.account.holding).isNull()
        assertThat(executed.account.undecided(session.date)).isFalse()
    }

    @Test
    fun `폐장 15분 전에 잔량이 부족하면 이월하고 다음 정규장 전량 청산 뒤 당일 진입을 막는다`() {
        val bought = active.buy(session, signal, depth, now).account
        val due = session.exitAt
        assertThat(bought.requestExit(session, due.minusMillis(1)).holding?.exit).isNull()
        val pending = bought.requestExit(session, due)
        assertThat(pending.holding?.exit).isEqualTo(ExitReason.CLOSE)
        val shallow = depth.copy(at = due, bid = checkNotNull(depth.bid).copy(size = "4".toBigDecimal()))
        assertThat(pending.sell(session, shallow, due).account).isEqualTo(pending)
        assertThat(pending.sell(session, depth.copy(at = session.close), session.close).fill).isNull()
        val next = RegularSession(session.open.plusSeconds(86400), session.close.plusSeconds(86400))
        val result = pending.sell(next, depth.copy(at = next.open), next.open)
        assertThat(result.fill?.quantity).isEqualTo(5)
        assertThat(result.account.holding).isNull()
        assertThat(result.account.undecided(next.date)).isFalse()
        assertThat(result.account.undecided(next.date.plusDays(1))).isTrue()
    }

    @Test
    fun `손상된 잔고와 거래일은 복원할 수 없다`() {
        val bought = active.buy(session, signal, depth, now).account
        val position = requireNotNull(bought.holding)
        assertThrows<IllegalArgumentException> { Balance("-1".toBigDecimal(), null, null) }
        assertThrows<IllegalArgumentException> { position.copy(cost = "301".toBigDecimal()) }
        assertThrows<IllegalArgumentException> { position.copy(quantity = 0) }
        assertThrows<IllegalArgumentException> { Balance(BigDecimal.ONE, position, null) }
        assertThrows<IllegalArgumentException> { PaperAccount.restore(bought.balance, bought.limit, true, null) }
    }

    private fun level(price: String): PriceLevel = PriceLevel(price.toBigDecimal(), "500".toBigDecimal())
}

package xyz.robinjoon.tosstrading.trading.adapter.outbound.persistence

import homelab.testing.postgres.MigratedPostgresDatabase
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import tools.jackson.module.kotlin.jacksonObjectMapper
import xyz.robinjoon.tosstrading.trading.application.model.AccountSnapshot
import xyz.robinjoon.tosstrading.trading.application.model.BookView
import xyz.robinjoon.tosstrading.trading.application.model.FillView
import xyz.robinjoon.tosstrading.trading.application.model.Monitor
import xyz.robinjoon.tosstrading.trading.application.model.QuoteLevel
import xyz.robinjoon.tosstrading.trading.application.model.SealedKeys
import xyz.robinjoon.tosstrading.trading.application.model.SignalView
import xyz.robinjoon.tosstrading.trading.application.model.TradingEvent
import xyz.robinjoon.tosstrading.trading.domain.account.Balance
import xyz.robinjoon.tosstrading.trading.domain.account.ExitReason
import xyz.robinjoon.tosstrading.trading.domain.account.PaperAccount
import xyz.robinjoon.tosstrading.trading.domain.account.Position
import java.sql.SQLException
import java.time.Instant
import java.time.LocalDate

class ExposedPaperAccountRepositoryTest {
    private val repository = ExposedPaperAccountRepository(jacksonObjectMapper())
    private val now = Instant.parse("2026-12-21T14:45:05Z")
    private val date = LocalDate.parse("2026-12-21")
    private val keys = SealedKeys("synthetic-ciphertext")
    private val started = AccountSnapshot(0, PaperAccount.create().start(), keys, now, now)
    private val signal = SignalView(date, "100".toBigDecimal(), "101".toBigDecimal(), "101.5".toBigDecimal())
    private val level = QuoteLevel("50.0001".toBigDecimal(), "12.50".toBigDecimal())
    private val book = BookView(now.minusMillis(500), level, level.copy(price = "49.97".toBigDecimal()))
    private val fill = FillView(5, level.price, "0.25".toBigDecimal(), null)
    private val event = TradingEvent(now, "SOXL 매수", "가상 체결", fill, book, signal)

    @Test
    fun `새 계좌는 정지 상태에 이벤트가 없고 별도 포지션은 가용 잔고에 합산하지 않는다`() {
        MigratedPostgresDatabase().use { db ->
            val initial = db.inTransaction { repository.read() }
            assertThat(initial).isEqualTo(AccountSnapshot(0, PaperAccount.create()))
            assertThat(db.inTransaction { repository.claim(now, now.plusSeconds(35)) }).isNull()
            assertThat(db.inTransaction { repository.history(0) }).isEmpty()
        }
    }

    @Test
    fun `복원한 보유 수량과 손절 대기 및 판단 시세가 처음 입력한 값과 같다`() {
        MigratedPostgresDatabase().use { db ->
            val position = Position(5, level.price, "250.2505".toBigDecimal(), now, now.plusSeconds(295), ExitReason.STOP)
            val balance = Balance("749.7495".toBigDecimal(), position, date)
            val account = PaperAccount.restore(balance, "300.00".toBigDecimal(), true, date)
            val expected = started.copy(account = account, monitor = Monitor(event.description, now, signal, book))
            assertThat(db.inTransaction { repository.save(expected, event) }).isTrue()
            val saved = db.inTransaction { repository.read() }
            assertThat(saved.revision).isEqualTo(1)
            assertThat(saved.account).isEqualTo(expected.account)
            assertThat(saved.monitor).isEqualTo(expected.monitor)
            assertThat(saved.keys?.envelope).isEqualTo(keys.envelope)
            assertThat(saved.connectedAt).isEqualTo(now)
            assertThat(saved.nextCheckAt).isEqualTo(now)
            assertThat(db.inTransaction { repository.history(1) }).containsExactly(event)
            assertThat(db.inTransaction { repository.history(0) }).isEmpty()
        }
    }

    @Test
    fun `조회 담당을 한 곳에만 배정하고 35초가 지나면 이전 담당 결과를 무효화한다`() {
        MigratedPostgresDatabase().use { db ->
            db.inTransaction { repository.save(started, null) }
            val first = requireNotNull(db.inTransaction { repository.claim(now, now.plusSeconds(35)) })
            assertThat(db.inTransaction { repository.claim(now.plusSeconds(34), now.plusSeconds(69)) }).isNull()
            val claimed = requireNotNull(db.inTransaction { repository.claim(now.plusSeconds(35), now.plusSeconds(70)) })
            assertThat(db.inTransaction { repository.save(first, event) }).isFalse()
            assertThat(db.inTransaction { repository.save(claimed, event) }).isTrue()
            assertThat(db.inTransaction { repository.save(claimed, event) }).isFalse()
            assertThat(db.inTransaction { repository.history(Long.MAX_VALUE) }).containsExactly(event)
        }
    }

    @Test
    fun `시세 조회 중 정지하면 과거 판단이 도착해도 거래 기록과 정지를 덮지 않는다`() {
        MigratedPostgresDatabase().use { db ->
            db.inTransaction { repository.save(started, null) }
            val old = requireNotNull(db.inTransaction { repository.claim(now, now.plusSeconds(35)) })
            val stopped =
                db.inTransaction {
                    val locked = repository.lock()
                    repository.save(locked.copy(account = locked.account.stop(), nextCheckAt = null), null)
                }
            assertThat(stopped).isTrue()
            assertThat(db.inTransaction { repository.save(old, event) }).isFalse()
            assertThat(db.inTransaction { repository.read().account.running }).isFalse()
            assertThat(db.inTransaction { repository.history(Long.MAX_VALUE) }).isEmpty()
            assertThat(db.inTransaction { repository.claim(now.plusSeconds(45), now.plusSeconds(80)) }).isNull()
        }
    }

    @Test
    fun `계좌는 하나만 허용하고 인증 정보와 등록 시각은 함께 있어야 한다`() {
        MigratedPostgresDatabase().use { db ->
            assertThrows<SQLException> { db.execute("INSERT INTO paper_account (id) VALUES (2)") }
            assertThrows<SQLException> { db.execute("UPDATE paper_account SET connected_at = now()") }
            assertThrows<SQLException> { db.execute("UPDATE paper_account SET next_check_at = now()") }
            assertThat(db.inTransaction { repository.read() }).isEqualTo(AccountSnapshot(0, PaperAccount.create()))
        }
    }
}

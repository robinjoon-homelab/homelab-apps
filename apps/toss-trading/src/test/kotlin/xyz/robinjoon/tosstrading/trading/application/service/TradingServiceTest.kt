package xyz.robinjoon.tosstrading.trading.application.service

import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import xyz.robinjoon.tosstrading.trading.application.model.AccountSnapshot
import xyz.robinjoon.tosstrading.trading.application.model.MarketDataException
import xyz.robinjoon.tosstrading.trading.application.model.MarketFailure
import xyz.robinjoon.tosstrading.trading.application.model.SealedKeys
import xyz.robinjoon.tosstrading.trading.application.model.TossKeys
import xyz.robinjoon.tosstrading.trading.application.port.input.Rejection
import xyz.robinjoon.tosstrading.trading.application.port.input.TradingRejected
import xyz.robinjoon.tosstrading.trading.application.port.output.CredentialVault
import xyz.robinjoon.tosstrading.trading.application.port.output.MarketDataGateway
import xyz.robinjoon.tosstrading.trading.domain.account.PaperAccount
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset.UTC

class TradingServiceTest {
    private val now = Instant.parse("2026-03-25T13:30:00Z")
    private val ledger = mockk<PaperLedger>()
    private val vault = mockk<CredentialVault>()
    private val market = mockk<MarketDataGateway>()
    private val service = TradingService(ledger, vault, market, Clock.fixed(now, UTC))
    private val initial = AccountSnapshot(0, PaperAccount.create())
    private val stored = SealedKeys("synthetic")
    private val keys = TossKeys("identity", "test-value")
    private val linked = initial.copy(keys = stored, connectedAt = now)

    @Test
    fun `등록되지 않았거나 복호화하지 못한 키로 시작할 수 없다`() {
        every { ledger.read() } returns initial
        assertRejected(Rejection.CONNECT_FIRST) { service.start() }
        every { ledger.read() } returns linked
        every { vault.open(stored) } returns null
        assertRejected(Rejection.KEY_UNREADABLE) { service.start() }
    }

    @Test
    fun `운용 중에는 키와 한도를 모두 잠근다`() {
        every { ledger.read() } returns linked.copy(account = linked.account.start(), nextCheckAt = now)
        assertRejected(Rejection.STOP_FIRST) { service.connect(keys) }
        assertRejected(Rejection.STOP_FIRST) { service.changeLimit("100".toBigDecimal()) }
    }

    @ParameterizedTest
    @CsvSource(
        "AUTHENTICATION,INVALID_KEYS",
        "FORBIDDEN,FORBIDDEN",
        "RATE_LIMITED,RATE_LIMITED",
        "INVALID_RESPONSE,UNAVAILABLE",
        "UNAVAILABLE,UNAVAILABLE",
    )
    fun `연결 검증 실패 시 안전한 오류만 반환한다`(
        reason: MarketFailure,
        rejection: Rejection,
    ) {
        every { ledger.read() } returns linked
        every { market.verify(keys) } throws MarketDataException(reason)
        assertRejected(rejection) { service.connect(keys) }
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "space here", "x\n", " "])
    fun `공백 또는 빈 인증 값을 거부한다`(invalid: String) {
        every { ledger.read() } returns initial
        assertRejected(Rejection.INVALID_KEYS) { service.connect(TossKeys(invalid, "test")) }
        assertRejected(Rejection.INVALID_KEYS) { service.connect(TossKeys("test", invalid)) }
    }

    @Test
    fun `잘못된 한도와 이전 버전 조작을 구별한다`() {
        every { ledger.read() } returns linked
        every { ledger.record(any(), any()) } returns false
        assertRejected(Rejection.INVALID_LIMIT) { service.changeLimit("300.01".toBigDecimal()) }
        assertRejected(Rejection.STALE_CHANGE) { service.changeLimit("300.00".toBigDecimal()) }
    }

    private fun assertRejected(
        expected: Rejection,
        action: () -> Unit,
    ) {
        val failure = assertThrows<TradingRejected> { action() }
        assertThat(failure.reason).isEqualTo(expected)
        assertThat(failure.stackTraceToString()).doesNotContain(keys.clientSecret)
    }
}

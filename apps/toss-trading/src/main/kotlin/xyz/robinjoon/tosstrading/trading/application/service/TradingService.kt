package xyz.robinjoon.tosstrading.trading.application.service

import xyz.robinjoon.tosstrading.trading.application.model.AccountSnapshot
import xyz.robinjoon.tosstrading.trading.application.model.Dashboard
import xyz.robinjoon.tosstrading.trading.application.model.MarketDataException
import xyz.robinjoon.tosstrading.trading.application.model.MarketFailure
import xyz.robinjoon.tosstrading.trading.application.model.TossKeys
import xyz.robinjoon.tosstrading.trading.application.model.TradingEvent
import xyz.robinjoon.tosstrading.trading.application.port.input.Rejection
import xyz.robinjoon.tosstrading.trading.application.port.input.TradingRejected
import xyz.robinjoon.tosstrading.trading.application.port.input.TradingUseCase
import xyz.robinjoon.tosstrading.trading.application.port.output.CredentialVault
import xyz.robinjoon.tosstrading.trading.application.port.output.MarketDataGateway
import xyz.robinjoon.tosstrading.trading.domain.account.PaperAccount
import java.math.BigDecimal
import java.time.Clock

class TradingService(
    private val ledger: PaperLedger,
    private val vault: CredentialVault,
    private val market: MarketDataGateway,
    private val clock: Clock,
) : TradingUseCase {
    override fun dashboard(): Dashboard = ledger.dashboard()

    override fun connect(keys: TossKeys) {
        val snapshot = stopped()
        if (!valid(keys.clientId) || !valid(keys.clientSecret)) throw TradingRejected(Rejection.INVALID_KEYS)
        try {
            market.verify(keys)
        } catch (failure: MarketDataException) {
            throw TradingRejected(failure.reason.rejection()).also { it.initCause(failure) }
        }
        val connected = snapshot.copy(keys = vault.seal(keys), connectedAt = clock.instant())
        record(connected, "토스증권 연결", "시세 조회를 확인했습니다. 모의매매를 시작할 수 있습니다.")
    }

    override fun changeLimit(limit: BigDecimal) {
        val snapshot = stopped()
        if (!PaperAccount.validLimit(limit)) throw TradingRejected(Rejection.INVALID_LIMIT)
        val account = snapshot.account.changeLimit(limit.setScale(2))
        record(snapshot.copy(account = account), "한도 변경", "매수 한도를 ${account.limit}달러로 설정했습니다.")
    }

    override fun start() {
        val snapshot = ledger.read()
        if (snapshot.account.running) return
        val keys = snapshot.keys ?: throw TradingRejected(Rejection.CONNECT_FIRST)
        if (vault.open(keys) == null) throw TradingRejected(Rejection.KEY_UNREADABLE)
        val started = snapshot.copy(account = snapshot.account.start(), nextCheckAt = clock.instant())
        record(started, "시작", "모의매매를 시작했습니다. 미국 정규장 일정을 확인합니다.")
    }

    override fun stop() = ledger.pause(clock.instant())

    private fun stopped(): AccountSnapshot {
        val snapshot = ledger.read()
        if (snapshot.account.running) throw TradingRejected(Rejection.STOP_FIRST)
        return snapshot
    }

    private fun record(
        snapshot: AccountSnapshot,
        kind: String,
        message: String,
    ) {
        val event = TradingEvent(clock.instant(), kind, message, null, null, null)
        val updated = snapshot.copy(monitor = snapshot.monitor.copy(status = message, lastCheckAt = null))
        if (!ledger.record(updated, event)) throw TradingRejected(Rejection.STALE_CHANGE)
    }

    private fun valid(value: String): Boolean = value.length in 1..2048 && value.all { it.code in 33..126 }
}

private fun MarketFailure.rejection(): Rejection =
    when (this) {
        MarketFailure.AUTHENTICATION -> Rejection.INVALID_KEYS
        MarketFailure.FORBIDDEN -> Rejection.FORBIDDEN
        MarketFailure.RATE_LIMITED -> Rejection.RATE_LIMITED
        MarketFailure.UNAVAILABLE, MarketFailure.INVALID_RESPONSE -> Rejection.UNAVAILABLE
    }

package xyz.robinjoon.tosstrading.trading.application.service

import xyz.robinjoon.tosstrading.trading.application.model.AccountSnapshot
import xyz.robinjoon.tosstrading.trading.application.model.MarketDataException
import xyz.robinjoon.tosstrading.trading.application.model.Monitor
import xyz.robinjoon.tosstrading.trading.application.model.TossKeys
import xyz.robinjoon.tosstrading.trading.application.port.input.CheckMarketUseCase
import xyz.robinjoon.tosstrading.trading.application.port.output.CredentialVault
import xyz.robinjoon.tosstrading.trading.application.port.output.MarketDataGateway
import xyz.robinjoon.tosstrading.trading.domain.account.PaperAccount
import xyz.robinjoon.tosstrading.trading.domain.account.RegularSession
import java.time.Clock
import java.time.ZoneId

private val newYork = ZoneId.of("America/New_York")

class MarketCheckService(
    private val ledger: PaperLedger,
    private val vault: CredentialVault,
    private val market: MarketDataGateway,
    private val clock: Clock,
) : CheckMarketUseCase {
    override fun checkMarket() {
        val snapshot = ledger.claim(clock.instant()) ?: return
        val keys = snapshot.keys?.let(vault::open)
        val decision =
            when (keys) {
                null -> MarketDecision.status(snapshot.account.stop(), clock.instant(), null, "키를 읽을 수 없어 정지했습니다. 인증 정보를 다시 등록하세요.")
                else -> evaluate(snapshot.account, keys)
            }
        record(snapshot, decision)
    }

    private fun evaluate(
        account: PaperAccount,
        keys: TossKeys,
    ): MarketDecision =
        try {
            val date = clock.instant().atZone(newYork).toLocalDate()
            val calendar = market.calendar(keys, date)
            val now = clock.instant()
            val session = calendar.today?.let { RegularSession(it.open, it.close) }
            val next = calendar.next?.open ?: now.plusSeconds(3600)
            when {
                session == null -> MarketDecision.status(account, now, next, "미국 휴장일입니다. 다음 정규장을 기다립니다.")
                now < session.open -> MarketDecision.status(account, now, session.open, "미국 정규장 개장을 기다립니다.")
                else -> TradingDay(session, next, MarketEvidence(market, keys), clock).assess(account, calendar.previous?.close)
            }
        } catch (failure: MarketDataException) {
            MarketDecision.unavailable(account, clock.instant(), failure.reason)
        }

    private fun record(
        snapshot: AccountSnapshot,
        decision: MarketDecision,
    ) {
        val previous = snapshot.monitor
        val event = decision.event
        val signal = event.signal ?: previous.signal
        val book = if (event.signal != null) event.book else event.book ?: previous.book
        val monitor = Monitor(event.description, event.at, signal, book)
        val updated = snapshot.copy(account = decision.account, nextCheckAt = decision.next, monitor = monitor)
        val repeated = event.description == previous.status && event.fill == null && event.book == null
        ledger.record(updated, event.takeUnless { repeated })
    }
}

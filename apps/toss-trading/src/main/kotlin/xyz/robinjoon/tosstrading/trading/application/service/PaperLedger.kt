package xyz.robinjoon.tosstrading.trading.application.service

import org.springframework.transaction.annotation.Transactional
import xyz.robinjoon.tosstrading.trading.application.model.AccountSnapshot
import xyz.robinjoon.tosstrading.trading.application.model.BalanceView
import xyz.robinjoon.tosstrading.trading.application.model.Dashboard
import xyz.robinjoon.tosstrading.trading.application.model.HoldingView
import xyz.robinjoon.tosstrading.trading.application.model.OperationView
import xyz.robinjoon.tosstrading.trading.application.model.TradingEvent
import xyz.robinjoon.tosstrading.trading.application.port.output.PaperAccountRepository
import java.time.Instant

@Transactional(readOnly = true)
class PaperLedger(
    private val accounts: PaperAccountRepository,
) {
    fun read(): AccountSnapshot = accounts.read()

    // 토큰 발급을 포함해 최대 다섯 번의 HTTP 요청이 끝날 때까지 다른 프로세스의 중복 조회를 막는다.
    @Transactional
    fun claim(now: Instant): AccountSnapshot? = accounts.claim(now, now.plusSeconds(35))

    @Transactional
    fun pause(now: Instant) {
        val snapshot = accounts.lock()
        if (!snapshot.account.running) return
        val message = "매수와 매도를 정지했습니다. 잔고와 거래 기록은 유지됩니다."
        val stopped =
            snapshot.copy(
                account = snapshot.account.stop(),
                nextCheckAt = null,
                monitor = snapshot.monitor.copy(status = message, lastCheckAt = null),
            )
        check(accounts.save(stopped, TradingEvent(now, "정지", message, null, null, null)))
    }

    @Transactional
    fun record(
        snapshot: AccountSnapshot,
        event: TradingEvent?,
    ): Boolean = accounts.save(snapshot, event)

    fun dashboard(): Dashboard {
        val snapshot = accounts.read()
        val monitor = snapshot.monitor
        val account = snapshot.account
        val holding = account.holding?.let { HoldingView(it.quantity, it.price, it.cost, it.acquiredAt, it.stopPrice(), it.exit != null) }
        val operation =
            OperationView(
                snapshot.connectedAt,
                account.running,
                account.limit,
                monitor.lastCheckAt,
                snapshot.nextCheckAt,
                monitor.status,
            )
        val balance = BalanceView(account.balance.cash, account.realized, account.balance.lastEntryDate, holding)
        return Dashboard(operation, balance, monitor.signal, monitor.book, accounts.history(snapshot.revision))
    }
}

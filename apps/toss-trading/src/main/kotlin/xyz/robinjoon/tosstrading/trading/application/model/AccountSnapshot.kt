package xyz.robinjoon.tosstrading.trading.application.model

import xyz.robinjoon.tosstrading.trading.domain.account.PaperAccount
import java.time.Instant

data class AccountSnapshot(
    val revision: Long,
    val account: PaperAccount,
    val keys: SealedKeys? = null,
    val connectedAt: Instant? = null,
    val nextCheckAt: Instant? = null,
    val monitor: Monitor = Monitor(),
) {
    init {
        require((keys == null) == (connectedAt == null))
        require(!account.running || keys != null)
        require(account.running == (nextCheckAt != null))
    }
}

data class Monitor(
    val status: String = "토스증권 API 키를 등록하고 모의매매를 시작하세요.",
    val lastCheckAt: Instant? = null,
    val signal: SignalView? = null,
    val book: BookView? = null,
)

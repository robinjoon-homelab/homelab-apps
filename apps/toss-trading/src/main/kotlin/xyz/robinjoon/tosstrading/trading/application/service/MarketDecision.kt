package xyz.robinjoon.tosstrading.trading.application.service

import xyz.robinjoon.tosstrading.trading.application.model.MarketFailure
import xyz.robinjoon.tosstrading.trading.application.model.TradingEvent
import xyz.robinjoon.tosstrading.trading.domain.account.PaperAccount
import xyz.robinjoon.tosstrading.trading.domain.account.Unfilled
import java.time.Instant

internal data class MarketDecision(
    val account: PaperAccount,
    val next: Instant?,
    val event: TradingEvent,
) {
    companion object {
        fun status(
            account: PaperAccount,
            now: Instant,
            next: Instant?,
            message: String,
        ): MarketDecision = MarketDecision(account, next, TradingEvent(now, "시장 확인", message, null, null, null))

        fun unavailable(
            account: PaperAccount,
            now: Instant,
            failure: MarketFailure,
        ): MarketDecision {
            val delay = if (failure == MarketFailure.FORBIDDEN && account.holding == null) 300L else 30L
            val message = "${failure.message()}. 거래 없이 다시 확인합니다."
            return MarketDecision(account, now.plusSeconds(delay), TradingEvent(now, "조회 실패", message, null, null, null))
        }
    }
}

internal fun MarketFailure.message(): String =
    when (this) {
        MarketFailure.AUTHENTICATION -> "토스증권 인증 실패"
        MarketFailure.FORBIDDEN -> "토스증권 접근 거절, 허용 IP와 시세 권한을 확인하세요"
        MarketFailure.RATE_LIMITED -> "토스증권 호출 한도 초과"
        MarketFailure.UNAVAILABLE -> "토스증권 연결 지연"
        MarketFailure.INVALID_RESPONSE -> "시세 형식 오류"
    }

internal fun Unfilled.message(): String =
    when (this) {
        Unfilled.CLOSED -> "허용된 체결 시간이 지났습니다."
        Unfilled.SIGNAL -> "SOXX 상승 조건을 충족하지 못했습니다."
        Unfilled.MISSING -> "호가 또는 호가 갱신 시각이 없습니다."
        Unfilled.TIMING -> "판단 이전, 미래 또는 10초를 초과한 호가입니다."
        Unfilled.DEPTH -> "최우선 호가의 잔량이 부족합니다."
        Unfilled.SPREAD -> "매수 호가가 매도 호가보다 높거나 같습니다."
        Unfilled.BUDGET -> "비용까지 포함하면 가용 현금이나 한도가 부족합니다."
    }

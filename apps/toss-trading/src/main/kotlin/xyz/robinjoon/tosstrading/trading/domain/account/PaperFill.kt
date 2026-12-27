package xyz.robinjoon.tosstrading.trading.domain.account

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant

data class PriceLevel(
    val price: BigDecimal,
    val size: BigDecimal,
) {
    fun available(): Boolean = price.signum() > 0 && size >= BigDecimal.ONE
}

data class MarketDepth(
    val at: Instant?,
    val ask: PriceLevel?,
    val bid: PriceLevel?,
) {
    fun issue(
        since: Instant,
        now: Instant,
    ): Unfilled? =
        when {
            at == null || ask == null || bid == null -> Unfilled.MISSING
            at < since || at > now || at < now.minusSeconds(10) -> Unfilled.TIMING
            !ask.available() || !bid.available() -> Unfilled.DEPTH
            bid.price >= ask.price -> Unfilled.SPREAD
            else -> null
        }
}

data class PaperFill(
    val quantity: Int,
    val price: BigDecimal,
    val fees: BigDecimal,
    val profit: BigDecimal? = null,
) {
    val gross: BigDecimal = quantity.toBigDecimal() * price

    companion object {
        fun purchase(
            budget: BigDecimal,
            ask: PriceLevel,
        ): PaperFill? {
            val affordable = budget.divideToIntegralValue(ask.price).min(Int.MAX_VALUE.toBigDecimal()).toInt()
            // 수수료도 한도 안에 들어오는 최대 정수 수량을 찾는다.
            var low = 0
            var high = affordable
            while (low < high) {
                val mid = high - (high - low) / 2
                val gross = ask.price * mid.toBigDecimal()
                if (gross + commission(gross) <= budget) low = mid else high = mid - 1
            }
            if (low == 0) return null
            return PaperFill(low, ask.price, commission(ask.price * low.toBigDecimal()))
        }

        fun sale(
            position: Position,
            bid: PriceLevel,
        ): PaperFill? {
            if (bid.size < position.quantity.toBigDecimal()) return null
            val gross = position.quantity.toBigDecimal() * bid.price
            val sec = (gross * BigDecimal("0.0000206")).setScale(2, RoundingMode.HALF_UP).max(BigDecimal("0.01"))
            val fees = commission(gross) + sec
            return PaperFill(position.quantity, bid.price, fees, gross - fees - position.cost)
        }

        private fun commission(gross: BigDecimal): BigDecimal =
            if (gross > BigDecimal.TEN) (gross * BigDecimal("0.001")).setScale(2, RoundingMode.DOWN) else BigDecimal.ZERO
    }
}

package xyz.robinjoon.tosstrading.trading.domain.account

import java.math.BigDecimal
import java.time.Instant

enum class ExitReason {
    STOP,
    CLOSE,
    OVERNIGHT,
}

data class Position(
    val quantity: Int,
    val price: BigDecimal,
    val cost: BigDecimal,
    val acquiredAt: Instant,
    val checkedThrough: Instant,
    val exit: ExitReason? = null,
) {
    init {
        require(quantity > 0 && price.signum() > 0)
        require(cost >= price * quantity.toBigDecimal() && cost <= PaperAccount.maxLimit)
        require(checkedThrough > acquiredAt.minusSeconds(60))
    }

    fun stopPrice(): BigDecimal = price * BigDecimal("0.96")
}

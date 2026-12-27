package xyz.robinjoon.flowbook.design.domain

/** 거절되면 새 값을 만들지 않으므로 호출자는 가지고 있던 값을 그대로 쓴다. */
sealed interface Verdict<out T> {
    data class Accepted<T>(
        val value: T,
        val warnings: List<Finding> = emptyList(),
    ) : Verdict<T>

    data class Rejected(
        val findings: List<Finding>,
    ) : Verdict<Nothing>
}

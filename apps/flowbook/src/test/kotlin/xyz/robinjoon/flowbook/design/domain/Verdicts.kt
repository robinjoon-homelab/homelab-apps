package xyz.robinjoon.flowbook.design.domain

fun <T> Verdict<T>.accepted(): T =
    when (this) {
        is Verdict.Accepted -> value
        is Verdict.Rejected -> throw AssertionError("거절됨: $findings")
    }

fun Verdict<*>.rejected(): List<Finding> =
    when (this) {
        is Verdict.Accepted -> throw AssertionError("거절되어야 하는데 받아들임")
        is Verdict.Rejected -> findings
    }

fun Verdict<*>.warned(): List<Finding> =
    when (this) {
        is Verdict.Accepted -> warnings
        is Verdict.Rejected -> throw AssertionError("거절됨: $findings")
    }

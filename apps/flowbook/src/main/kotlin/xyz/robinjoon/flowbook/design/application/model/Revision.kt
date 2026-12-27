package xyz.robinjoon.flowbook.design.application.model

import java.time.Instant

/** 버전 하나를 누가 언제 왜 만들었는지. */
data class Revision(
    val summary: String?,
    val author: String,
    val client: String?,
    val at: Instant,
)

/** 흐름이나 디자인 시스템의 버전 하나. */
data class FlowVersion(
    val number: Int,
    val revision: Revision,
)

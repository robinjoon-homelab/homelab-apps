package xyz.robinjoon.flowbook.design.application.model

import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.PartId
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import xyz.robinjoon.flowbook.design.domain.flow.FlowLabel
import xyz.robinjoon.flowbook.design.domain.flow.Stage
import xyz.robinjoon.flowbook.design.domain.kit.KitChange
import java.util.UUID

/** 응답을 잃고 다시 보낸 요청을 알아보는 표시. [fingerprint]가 다르면 같은 [opId]라도 다른 요청이다. */
data class RequestMark(
    val opId: String,
    val fingerprint: String,
)

/** 스페이스는 ID나 slug로 가리킨다. */
sealed interface FlowAim {
    data class Existing(
        val flow: FlowId,
        val base: Int?,
    ) : FlowAim

    data class New(
        val space: String,
        val label: FlowLabel,
    ) : FlowAim
}

/** [mark]가 null이면 저장하지 않고 판정만 한다. */
data class FlowWrite(
    val aim: FlowAim,
    val ops: List<FlowOp>,
    val mark: RequestMark?,
    val summary: String?,
)

sealed interface KitOp {
    data class Change(
        val change: KitChange,
    ) : KitOp

    /** 다른 연산을 모두 적용한 초안을 발행한다. */
    data object Publish : KitOp
}

/** [mark]가 null이면 저장하지 않고 판정만 한다. */
data class KitWrite(
    val space: String,
    val base: Int?,
    val ops: List<KitOp>,
    val mark: RequestMark?,
    val summary: String?,
)

/** [stage]는 흐름에만 있다. [left]는 지금 단계를 끝내려면 남은 일의 수다. */
data class Progress(
    val stage: Stage?,
    val left: Int,
    val warnings: List<Finding> = emptyList(),
)

/** 저장한 결과. [created]는 새로 만든 흐름이나 스페이스의 ID다. */
data class Receipt(
    val space: SpaceId,
    val created: UUID? = null,
    val version: Int? = null,
    val released: Int? = null,
    val progress: Progress? = null,
)

/** [op]는 원인이 된 연산의 자리다. 여러 연산이 함께 만든 문제면 null이다. [alternatives]는 예외 대신 써 볼 부품이다. */
data class LocatedFinding(
    val finding: Finding,
    val op: Int? = null,
    val alternatives: List<PartId> = emptyList(),
)

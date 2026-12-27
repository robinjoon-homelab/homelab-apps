package xyz.robinjoon.flowbook.design.application.model

import xyz.robinjoon.flowbook.design.domain.flow.Flow
import xyz.robinjoon.flowbook.design.domain.flow.FlowLabel
import xyz.robinjoon.flowbook.design.domain.kit.KitDesign
import xyz.robinjoon.flowbook.design.domain.space.Space

/** 답을 기다리는 스레드 수. 해결한 것은 세지 않는다. */
data class ThreadCounts(
    val open: Int = 0,
    val answered: Int = 0,
)

/** [release]는 마지막에 발행한 디자인 시스템 버전이다. 아직 없으면 null이다. */
data class SpaceCard(
    val space: SpaceRow,
    val flows: Int,
    val release: Int?,
    val threads: ThreadCounts,
)

/** [updated]는 지금 버전을 만든 기록이다. */
data class FlowCard(
    val flow: FlowRow,
    val updated: Revision,
    val threads: ThreadCounts,
)

/** [draftChanged]면 마지막 발행 뒤에 초안이 바뀌었다. */
data class SpaceHead(
    val space: Space,
    val release: Int?,
    val draftChanged: Boolean,
)

data class SpacePage(
    val head: SpaceHead,
    val flows: List<FlowCard>,
)

/** [version]이 null이면 초안이다. [releases]는 새 버전부터다. */
data class KitPage(
    val version: Int?,
    val releases: List<FlowVersion>,
    val design: KitDesign,
)

/** [flow]는 고른 버전의 모습이고 [latest]는 지금 버전이다. */
data class FlowPage(
    val flow: Flow,
    val latest: Int,
    val space: SpaceRow,
)

/** 흐름의 답이 달라졌는지 본문을 읽지 않고 알 수 있는 값. */
data class FlowMark(
    val version: Int,
    val discussion: Int,
    val label: FlowLabel,
    val space: SpaceRow,
)

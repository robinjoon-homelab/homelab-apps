package xyz.robinjoon.flowbook.design.application.model

import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.Role
import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import xyz.robinjoon.flowbook.design.domain.flow.FlowTarget
import xyz.robinjoon.flowbook.design.domain.flow.Stage
import xyz.robinjoon.flowbook.design.domain.flow.graph.Frame
import xyz.robinjoon.flowbook.design.domain.flow.graph.Node
import xyz.robinjoon.flowbook.design.domain.flow.graph.NodeId
import xyz.robinjoon.flowbook.design.domain.flow.graph.TransitionId
import xyz.robinjoon.flowbook.design.domain.flow.screen.ElementId
import xyz.robinjoon.flowbook.design.domain.kit.KitDesign

/** 스페이스는 ID나 slug로 가리킨다. */
sealed interface ReadAim {
    data class OfFlow(
        val flow: FlowId,
    ) : ReadAim

    data class OfSpace(
        val space: String,
    ) : ReadAim
}

data class ReadRequest(
    val aim: ReadAim,
    val since: Int?,
    val questions: List<Question>,
)

/** 비운 조건은 따지지 않고, 적은 조건은 모두 맞아야 한다. */
data class ElementFilter(
    val text: String? = null,
    val part: String? = null,
    val role: Role? = null,
    val transition: TransitionId? = null,
)

sealed interface KitChoice {
    /** 흐름이 쓰는 버전. 스페이스에서 물으면 마지막에 발행한 버전이고, 둘 다 없으면 초안이다. */
    data object Usual : KitChoice

    data object Draft : KitChoice

    data class Released(
        val version: Int,
    ) : KitChoice
}

sealed interface Question {
    data object Status : Question

    data class GraphAround(
        val node: NodeId?,
    ) : Question

    data class ScreenText(
        val node: NodeId,
        val element: ElementId?,
    ) : Question

    data class Rows(
        val node: NodeId,
    ) : Question

    data class Search(
        val filter: ElementFilter,
    ) : Question

    data class Kit(
        val choice: KitChoice,
    ) : Question

    data object Changes : Question

    data object Versions : Question
}

/** [kit]은 흐름이 쓰는 디자인 시스템 버전이다. */
data class FlowStatus(
    val stage: Stage,
    val kit: Int?,
    val frame: Frame,
    val left: List<Finding>,
    val openThreads: Int,
)

data class ElementRow(
    val id: ElementId,
    val part: String,
    val text: String,
    val transitions: List<TransitionId>,
)

data class ElementPlace(
    val node: NodeId,
    val element: ElementId,
)

sealed interface Answer {
    data class OfStatus(
        val status: FlowStatus,
    ) : Answer

    /** [released]는 마지막에 발행한 번호다. 아직 없으면 0이다. */
    data class OfKitStatus(
        val released: Int,
        val left: List<Finding>,
    ) : Answer

    data class OfGraph(
        val nodes: List<Node>,
    ) : Answer

    data class OfBody(
        val body: BodyText,
    ) : Answer

    data class OfRows(
        val rows: List<ElementRow>,
    ) : Answer

    data class OfSearch(
        val places: List<ElementPlace>,
    ) : Answer

    /** [released]가 null이면 초안이다. */
    data class OfKit(
        val released: Int?,
        val design: KitDesign,
    ) : Answer

    data class OfChanges(
        val targets: Set<FlowTarget>,
    ) : Answer

    /** 새 버전부터 준다. */
    data class OfVersions(
        val versions: List<FlowVersion>,
    ) : Answer

    /** 물은 대상이 없다. 다른 질문에는 그대로 답한다. */
    data class Missing(
        val what: String,
    ) : Answer
}

/** [answers]가 null이면 물은 뒤로 바뀐 것이 없다. */
data class ReadResult(
    val version: Int,
    val answers: List<Answer>?,
)

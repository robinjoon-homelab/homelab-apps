package xyz.robinjoon.flowbook.design.domain.flow.graph

enum class Trigger {
    USER,
    SYSTEM,
    TIME,
    EXTERNAL,
}

enum class Outcome {
    NEXT,
    SUCCESS,
    FAILURE,
    NONE,
    DENIED,
    CANCELLED,
    OTHERWISE,
}

enum class Opening {
    PAGE,
    IN_PLACE,
    SHEET,
    POPUP,
    CLOSE,
    NEW_WINDOW,
}

/** 이 이동을 고르게 되는 결과와 그 조건. */
data class Branch(
    val outcome: Outcome,
    val condition: String? = null,
)

/** 출발 노드는 이 이동을 담고 있는 [Node]다. 여기에 다시 적지 않는다. */
data class Transition(
    val id: TransitionId,
    val to: NodeId,
    val trigger: Trigger,
    val label: String,
    val branch: Branch = Branch(Outcome.NEXT),
    val opening: Opening = Opening.PAGE,
)

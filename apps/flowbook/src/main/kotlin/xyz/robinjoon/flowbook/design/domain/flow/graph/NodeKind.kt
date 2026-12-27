package xyz.robinjoon.flowbook.design.domain.flow.graph

enum class StateKind {
    LOADING,
    EMPTY,
    FAILED,
    INPUT_ERROR,
    SUBMITTING,
    SUBMIT_FAILED,
    OTHER,
}

enum class ScreenContent {
    LIST,
    DETAIL,
    FORM,
    NONE,
}

sealed interface NodeKind {
    data object Start : NodeKind

    data class Screen(
        val content: ScreenContent,
    ) : NodeKind

    data class State(
        val screen: NodeId,
        val kind: StateKind,
    ) : NodeKind

    data object Decision : NodeKind

    data object Process : NodeKind

    data object External : NodeKind

    data object End : NodeKind

    /** 본문이 붙어 사용자가 무언가를 누를 수 있는 노드. */
    val drawable: Boolean get() = this is Screen || this is State
}

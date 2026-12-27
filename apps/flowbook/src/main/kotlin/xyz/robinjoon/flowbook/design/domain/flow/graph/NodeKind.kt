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

    /** [frame]이 null이면 흐름의 기본 크기를 쓴다. */
    data class Screen(
        val content: ScreenContent,
        val frame: Frame? = null,
    ) : NodeKind

    data class State(
        val screen: NodeId,
        val kind: StateKind,
    ) : NodeKind

    data object Decision : NodeKind

    data object Process : NodeKind

    data object External : NodeKind

    data object End : NodeKind

    /** 저절로 끝나기를 기다리는 상태. 사용자가 할 수 있는 일이 없을 수 있어 스스로 빠져나와야 한다. */
    val waiting: Boolean get() = this is State && (kind == StateKind.LOADING || kind == StateKind.SUBMITTING)

    /** 본문이 붙어 사용자가 무언가를 누를 수 있는 노드. */
    val drawable: Boolean get() = this is Screen || this is State
}

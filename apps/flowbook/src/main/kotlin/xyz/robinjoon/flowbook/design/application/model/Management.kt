package xyz.robinjoon.flowbook.design.application.model

import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import xyz.robinjoon.flowbook.design.domain.space.GitRemote

/** 내용을 고치지 않는 관리 일. 스페이스는 ID나 slug로 가리킨다. */
sealed interface Management {
    data class CreateSpace(
        val name: String,
        val slug: String,
        val remote: GitRemote?,
    ) : Management

    data class LinkRemote(
        val space: String,
        val remote: GitRemote,
    ) : Management

    data class RenameSpace(
        val space: String,
        val name: String,
    ) : Management

    data class RenameFlow(
        val flow: FlowId,
        val title: String,
    ) : Management

    data class MoveFlow(
        val flow: FlowId,
        val path: String,
    ) : Management

    data class TrashFlow(
        val flow: FlowId,
    ) : Management

    data class UntrashFlow(
        val flow: FlowId,
    ) : Management

    /** 이전 [version]의 내용을 새 버전으로 저장한다. 흐름 전체를 바꾸므로 [base]가 지금 버전이어야 한다. */
    data class RestoreFlow(
        val flow: FlowId,
        val version: Int,
        val base: Int?,
    ) : Management
}

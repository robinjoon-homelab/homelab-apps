package xyz.robinjoon.flowbook.design.application.model

import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.design.domain.flow.FlowId
import xyz.robinjoon.flowbook.design.domain.flow.FlowLabel
import xyz.robinjoon.flowbook.design.domain.flow.Stage
import xyz.robinjoon.flowbook.design.domain.space.GitRemote

/** 목록에서 마지막으로 받은 흐름. 그 뒤부터 이어서 읽는다. */
data class FlowCursor(
    val path: String,
    val id: FlowId,
)

/** [space]는 ID나 slug다. [after]는 앞서 받은 [Listing.next]다. */
data class FindRequest(
    val remote: GitRemote? = null,
    val space: String? = null,
    val text: String? = null,
    val trashed: Boolean = false,
    val after: FlowCursor? = null,
)

data class SpaceRow(
    val id: SpaceId,
    val name: String,
    val slug: String,
)

/** 저장할 때 계산해 둔 단계를 그대로 보여 준다. */
data class FlowRow(
    val id: FlowId,
    val space: SpaceId,
    val label: FlowLabel,
    val stage: Stage,
    val version: Int,
)

data class Listing(
    val spaces: List<SpaceRow>,
    val flows: List<FlowRow>,
    val next: FlowCursor?,
)

/** 목록을 만들 때 저장소에 묻는 조건. */
data class FlowListQuery(
    val spaces: Set<SpaceId>,
    val text: String?,
    val trashed: Boolean,
    val after: FlowCursor?,
    val limit: Int,
)

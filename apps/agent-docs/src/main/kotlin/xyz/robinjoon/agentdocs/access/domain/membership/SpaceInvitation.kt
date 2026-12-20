package xyz.robinjoon.agentdocs.access.domain.membership

import xyz.robinjoon.agentdocs.access.domain.GitHubLogin
import xyz.robinjoon.agentdocs.access.domain.user.UserId
import java.time.Instant
import java.util.UUID

// 초대 당시의 스페이스 ID와 GitHub 로그인은 멤버십 변경 뒤에도 유지한다.
data class SpaceInvitation(
    val spaceId: UUID,
    val login: GitHubLogin,
    val invitedBy: UserId,
    val invitedAt: Instant,
)

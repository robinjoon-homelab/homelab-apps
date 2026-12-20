package xyz.robinjoon.agentdocs.access.application.port.input

// 계정과 연결은 로그인한 본인만, 멤버십은 소유자만 관리한다.
class OwnerOnlyException(
    action: String,
) : RuntimeException("$action is not allowed for this caller")

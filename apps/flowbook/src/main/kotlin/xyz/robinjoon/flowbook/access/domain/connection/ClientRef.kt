package xyz.robinjoon.flowbook.access.domain.connection

/** 연결할 때의 클라이언트 모습. 클라이언트가 나중에 이름을 바꿔도 이미 만든 연결은 그대로 보인다. */
data class ClientRef(
    val clientId: String,
    val name: String,
    val host: String?,
) {
    /** 이름은 누구나 지어낼 수 있다. "Claude Code (claude.ai)"라는 이름으로 등록해도 구별되도록 출처를 항상 뒤에 붙인다. */
    val label: String get() = "$name (${host ?: "출처 미확인"})"
}

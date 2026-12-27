package xyz.robinjoon.flowbook.access.domain.connection

/** 연결할 때의 클라이언트 모습. 클라이언트가 나중에 이름을 바꿔도 이미 만든 연결은 그대로 보인다. */
data class ClientRef(
    val clientId: String,
    val name: String,
    val host: String?,
) {
    /** 이름은 누구나 지어낼 수 있으므로 서버가 확인한 호스트가 있으면 함께 보여 준다. */
    val label: String get() = if (host == null) name else "$name ($host)"
}

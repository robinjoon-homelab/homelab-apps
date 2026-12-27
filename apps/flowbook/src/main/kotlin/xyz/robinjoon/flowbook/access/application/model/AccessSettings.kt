package xyz.robinjoon.flowbook.access.application.model

/** [issuer]는 사람과 MCP 클라이언트가 쓰는 이 서버의 주소이고, 토큰은 [resource]에만 쓸 수 있다. */
class AccessSettings(
    owner: String,
    publicUrl: String,
) {
    private val owner = owner.trim()
    val issuer: String = publicUrl.trim().trimEnd('/')
    val resource: String get() = "$issuer/mcp"

    init {
        require(this.owner.isNotEmpty()) { "Set access.owner to the GitHub login that may sign in." }
    }

    /** GitHub은 로그인 이름의 대소문자를 구분하지 않는다. */
    fun isOwner(login: String): Boolean = login.equals(owner, ignoreCase = true)

    /** resource는 보내지 않아도 되고, 같은 값을 두 번 보내는 클라이언트도 있다(RFC 8707). */
    fun accepts(resources: List<String>): Boolean = resources.all { it.trimEnd('/') == resource }
}

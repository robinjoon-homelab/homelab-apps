package xyz.robinjoon.agentdocs.client

import io.ktor.http.HttpMethod
import io.ktor.http.Url
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import kotlin.time.Clock
import kotlin.time.Instant

@Serializable
data class AdminConnection(
    val id: String,
    val name: String = "",
    val clientHost: String? = null,
    val kind: String,
    val clientId: String? = null,
    val createdAt: String,
    val lastUsedAt: String? = null,
    val expiresAt: String,
    val revokedAt: String? = null,
) {
    init {
        require(kind == "agent" || kind == "script") { "알 수 없는 연결 종류입니다." }
    }

    fun active(now: Instant) = revokedAt == null && Instant.parse(expiresAt) > now
}

class AdminIssued<T>(val item: T, val secret: String)

private val scopes = listOf("read", "comment", "edit")

@Serializable
data class AdminAccount(
    val id: String,
    val name: String,
    val clients: List<String>,
    val spaces: Map<String, String>,
    val manageGlobalLibrary: Boolean = false,
) {
    init {
        require(spaces.values.all { it in scopes }) { "알 수 없는 스페이스 권한입니다." }
    }
}

fun accountFor(accounts: List<AdminAccount>, connection: AdminConnection): AdminAccount? {
    val key = when (connection.kind) {
        "agent" -> connection.clientId ?: return null
        "script" -> "script:${connection.id}"
        else -> return null
    }
    return accounts.singleOrNull { key in it.clients }
}

data class AdminGrant(
    val spaces: Map<String, String> = emptyMap(),
    val global: Boolean = false,
    val days: String = "90",
    val accountId: String? = null,
) {
    internal fun permissions(owner: Boolean): JsonObject {
        require(!global || owner) { "전역 라이브러리 관리는 소유자만 위임할 수 있습니다." }
        require(spaces.all { (id, scope) -> id.isNotBlank() && scope in scopes }) { "스페이스 권한을 확인하세요." }
        return buildJsonObject {
            put("spaces", Json.encodeToJsonElement(spaces))
            put("manageGlobalLibrary", global)
        }
    }

    internal fun payload(owner: Boolean, name: String? = null): JsonObject {
        if (name != null) {
            require(name.isNotBlank()) { "이름을 입력하세요." }
            require(accountId == null) { "스크립트 토큰은 독립된 계정을 사용합니다." }
        }
        if (accountId == null) {
            require(spaces.isNotEmpty()) { "허용할 스페이스를 하나 이상 고르세요." }
        } else {
            require(accountId.isNotBlank() && spaces.isEmpty() && !global) { "기존 계정의 권한은 별도로 변경하세요." }
        }
        val duration = days.toIntOrNull()
        require(duration != null && duration in 1..365) { "만료 기간은 1~365일이어야 합니다." }
        val permissions = permissions(owner)
        return buildJsonObject {
            if (name != null) put("name", name.trim())
            if (accountId != null) put("accountId", accountId)
            put("permissions", permissions)
            put("expiresInDays", duration)
        }
    }
}

private suspend fun Server.checkCeiling(grant: AdminGrant, owner: Boolean) {
    if (owner || grant.spaces.isEmpty()) return
    val allowed = list("/api/spaces").associate { it.required("id") to it.value("permission") }
    require(grant.spaces.all { (id, scope) ->
        val max = allowed[id] ?: return@all false
        scopes.indexOf(scope) <= scopes.indexOf(max)
    }) { "현재 스페이스 권한을 초과할 수 없습니다." }
}

suspend fun ClientStore.adminConnections(): List<AdminConnection> = withRemote {
    val now = Clock.System.now()
    list("/api/connections").map { it.adminValue<AdminConnection>() }
        .sortedWith(compareByDescending<AdminConnection> { it.active(now) }.thenByDescending { it.lastUsedAt ?: it.createdAt })
}

private suspend fun Server.accounts() = list("/api/connections/accounts").map { it.adminValue<AdminAccount>() }

suspend fun ClientStore.adminAccounts(): List<AdminAccount> = withRemote { accounts() }

suspend fun ClientStore.issueAdminToken(name: String, grant: AdminGrant): AdminIssued<AdminConnection> = withRemote {
    val body = grant.payload(owner, name)
    checkCeiling(grant, owner)
    val issued = requestJson("/api/connections", HttpMethod.Post, body).jsonObject
    AdminIssued(issued.getValue("connection").adminValue(), issued.required("token"))
}

suspend fun ClientStore.updateAdminAccount(id: String, grant: AdminGrant) = withRemote<Unit> {
    require(grant.accountId == null || grant.accountId == id) { "선택한 계정이 다릅니다." }
    val body = grant.permissions(owner)
    checkCeiling(grant, owner)
    requestJson("/api/connections/accounts/${adminKey(id)}", HttpMethod.Patch, body)
}

suspend fun ClientStore.revokeAdminConnection(id: String) = withRemote<Unit> {
    requestJson("/api/connections/${adminKey(id)}", HttpMethod.Delete)
}

@Serializable
data class AdminClient(val id: String, val name: String = "", val host: String? = null, val kind: String)

@Serializable
data class AdminRequest(
    val id: String,
    val client: AdminClient,
    val redirectHost: String,
    val requestedScope: String? = null,
    val expiresAt: String,
    @kotlinx.serialization.Transient internal val session: Any? = null,
) {
    val label get() = client.host ?: client.name.ifBlank { client.id }
    val warn get() = client.host != null && redirectHost !in setOf(client.host, "localhost", "127.0.0.1")
}

suspend fun ClientStore.adminRequest(id: String): AdminRequest = withRemote {
    get("/api/oauth/requests/${adminKey(id)}").adminValue<AdminRequest>().copy(session = sessionIdentity).also {
        check(it.id == id) { "요청 식별자가 다릅니다." }
        check(it.client.kind in setOf("registered", "metadata_document")) { "알 수 없는 클라이언트 종류입니다." }
        check(it.requestedScope == null || it.requestedScope in scopes) { "알 수 없는 요청 권한입니다." }
    }
}

internal fun validAdminRedirect(url: String, host: String): Boolean {
    if (url.any { it.isWhitespace() || it.isISOControl() || it == '\\' } || '#' in url) return false
    val loopback = host in setOf("localhost", "127.0.0.1", "[::1]", "::1")
    if (!url.startsWith("https://") && !(loopback && url.startsWith("http://"))) return false
    return runCatching {
        val target = Url(url)
        target.host.equals(host, ignoreCase = true) && target.user == null && target.password == null
    }.getOrDefault(false)
}

private suspend fun Server.validateAccount(request: AdminRequest, approval: AdminGrant) {
    val accounts = accounts()
    val known = accounts.singleOrNull { request.client.id in it.clients }
    if (known != null) {
        require(approval.accountId == known.id) { "기존 에이전트 계정을 다시 확인하세요." }
    } else if (approval.accountId != null) {
        val selected = accounts.singleOrNull { it.id == approval.accountId }
        require(request.client.kind == "registered" && request.client.id.startsWith("adc_") &&
            selected != null && selected.clients.isNotEmpty() && selected.clients.none { it.startsWith("script:") }
        ) { "새 동적 등록만 기존 OAuth 계정에 연결할 수 있습니다." }
    }
}

suspend fun ClientStore.decideAdminRequest(request: AdminRequest, approval: AdminGrant?): String = withRemote {
    check(request.session === sessionIdentity) { "로그인 상태가 변경됐습니다. 연결 요청을 다시 여세요." }
    check(Instant.parse(request.expiresAt) > Clock.System.now()) { "연결 요청이 만료되었습니다." }
    val operation = if (approval == null) "deny" else "approve"
    val path = "/api/oauth/requests/${adminKey(request.id)}/$operation"
    val body = approval?.payload(owner)
    if (approval != null) {
        validateAccount(request, approval)
        checkCeiling(approval, owner)
    }
    val target = requestJson(path, HttpMethod.Post, body).jsonObject.required("redirectTo")
    check(validAdminRedirect(target, request.redirectHost)) { "확인한 클라이언트 주소와 돌아갈 주소가 다릅니다." }
    target
}

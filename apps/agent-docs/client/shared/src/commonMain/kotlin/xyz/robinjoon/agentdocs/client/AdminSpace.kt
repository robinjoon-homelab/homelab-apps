package xyz.robinjoon.agentdocs.client

import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

private val adminJson = Json { ignoreUnknownKeys = true; coerceInputValues = true }

internal inline fun <reified T> JsonElement.adminValue(): T = try {
    adminJson.decodeFromJsonElement<T>(this)
} catch (_: IllegalArgumentException) {
    error("서버 응답 형식을 확인하세요.")
}

internal fun adminKey(value: String): String {
    require(value.matches(Regex("[A-Za-z0-9_~-]+"))) { "요청 식별자를 확인하세요." }
    return value
}

internal suspend fun <T> ClientStore.asOwner(block: suspend Server.() -> T): T {
    check(owner && login != null) { "접근 권한이 없습니다." }
    return withRemote(block)
}

@Serializable
data class AdminLink(val kind: String, val value: String) {
    fun normalized(): AdminLink {
        val trimmed = value.trim()
        return copy(value = if (kind == "local_path" && trimmed.startsWith('/')) {
            trimmed.trimEnd('/').ifEmpty { "/" }
        } else trimmed)
    }

    fun valid() = when (kind) {
        "github_repository" -> value.matches(Regex("[\\w.-]+/[\\w.-]+"))
        "github_organization" -> value.matches(Regex("[\\w.-]+"))
        "local_path" -> value.startsWith('/')
        "url" -> value.matches(Regex("https?://\\S+"))
        else -> false
    }
}

@Serializable
data class AdminGuide(val documentId: String, val title: String, val path: String)

@Serializable
data class AdminSpace(
    val id: String,
    val slug: String,
    val name: String,
    val description: String = "",
    val links: List<AdminLink> = emptyList(),
    val archivedAt: String? = null,
    val agentGuide: AdminGuide? = null,
    val agentGuideIssue: String? = null,
    val defaultRepository: String? = null,
    val lastActivityAt: String? = null,
    val createdAt: String = "",
)

suspend fun ClientStore.adminSpaces(): List<AdminSpace> = asOwner {
    list("/api/spaces").map { it.adminValue<AdminSpace>() }.sortedByDescending { it.lastActivityAt ?: it.createdAt }
}

suspend fun ClientStore.adminSpace(slug: String): AdminSpace = asOwner {
    get("/api/spaces/${adminKey(slug)}").adminValue()
}

private suspend fun ClientStore.patchSpace(slug: String, data: JsonObject): AdminSpace = asOwner {
    requestJson("/api/spaces/${adminKey(slug)}", HttpMethod.Patch, data).adminValue()
}

suspend fun ClientStore.setAdminGuide(slug: String, id: String?) =
    patchSpace(slug, buildJsonObject { put("agentGuideDocumentId", id) })

suspend fun ClientStore.setAdminRepository(slug: String, repository: String?) =
    patchSpace(slug, buildJsonObject { put("defaultRepository", repository) })

suspend fun ClientStore.archiveAdminSpace(slug: String, archived: Boolean) =
    patchSpace(slug, buildJsonObject { put("archived", archived) })

suspend fun ClientStore.saveAdminSpace(before: AdminSpace, draft: AdminSpace): AdminSpace {
    val slug = draft.slug.trim()
    val name = draft.name.trim()
    val description = draft.description.trim()
    val links = draft.links.map(AdminLink::normalized)
    val errors = buildList {
        if (!slug.matches(Regex("[a-z0-9](?:[a-z0-9-]{0,48}[a-z0-9])?"))) {
            add("슬러그는 영문 소문자, 숫자, 하이픈으로 1~50자이며 하이픈으로 시작하거나 끝날 수 없습니다.")
        }
        if (name.isBlank()) add("이름을 입력하세요.")
        if (name.length > 100) add("이름은 100자 이하여야 합니다.")
        if (!links.all(AdminLink::valid)) {
            add("외부 링크 값을 확인하세요. 저장소는 owner/repo, URL은 http(s)://, 로컬 경로는 /로 시작하는 절대 경로(pwd 결과)입니다.")
        }
    }
    require(errors.isEmpty()) { errors.joinToString("\n") }
    val patch = buildJsonObject {
        if (slug != before.slug) put("slug", slug)
        if (name != before.name) put("name", name)
        if (description != before.description) put("description", description)
        if (links != before.links) put("links", Json.encodeToJsonElement(links))
    }
    return if (patch.isEmpty()) before else patchSpace(before.slug, patch)
}

@Serializable
data class AdminMember(val id: String, val login: String, val role: String, val state: String, val avatarUrl: String)

suspend fun ClientStore.adminMembers(space: String): List<AdminMember> = asOwner {
    list("/api/memberships?space=${space.encodeURLParameter()}").map { it.adminValue() }
}

suspend fun ClientStore.inviteAdminMember(space: String, login: String, role: String): AdminMember = asOwner {
    val user = login.trim()
    require(space.isNotBlank() && user.length in 1..39 && user.matches(Regex("[a-zA-Z0-9]+(?:-[a-zA-Z0-9]+)*")) &&
        role in setOf("editor", "commenter")) {
        "GitHub 로그인과 역할을 확인하세요. 로그인은 영문·숫자·안쪽 하이픈으로 39자 이하입니다."
    }
    requestJson("/api/memberships", HttpMethod.Post, buildJsonObject {
        put("space", space)
        put("login", user)
        put("role", role)
    }).adminValue()
}

suspend fun ClientStore.changeAdminMember(id: String, role: String): AdminMember = asOwner {
    require(role in setOf("editor", "commenter")) { "역할을 확인하세요." }
    requestJson("/api/memberships/${adminKey(id)}", HttpMethod.Patch, buildJsonObject { put("role", role) }).adminValue()
}

suspend fun ClientStore.revokeAdminMember(id: String) = asOwner<Unit> {
    requestJson("/api/memberships/${adminKey(id)}", HttpMethod.Delete)
}

@Serializable
data class AdminTrashItem(val id: String, val title: String = "", val path: String, val trashedAt: String)

suspend fun ClientStore.adminTrash(slug: String): List<AdminTrashItem> = asOwner {
    list("/api/spaces/${adminKey(slug)}/trash").map { it.adminValue() }
}

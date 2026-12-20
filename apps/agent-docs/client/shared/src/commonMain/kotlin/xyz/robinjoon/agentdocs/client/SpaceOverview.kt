package xyz.robinjoon.agentdocs.client

import io.ktor.http.encodeURLParameter
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject

data class SpaceOverview(val space: ClientSpace, val links: List<SpaceHomeLink>)
data class SpaceHomeLink(val kind: String, val value: String) {
    val href: String? get() = when {
        kind == "github_repository" && value.matches(Regex("[\\w.-]+/[\\w.-]+")) -> "https://github.com/$value"
        kind == "github_organization" && value.matches(Regex("[\\w.-]+")) -> "https://github.com/$value"
        kind == "url" && value.matches(Regex("https?://\\S+")) -> value
        else -> null
    }
}

suspend fun ClientStore.homeByActivity(): List<ClientSpace> = withRemote {
    list("/api/spaces").sortedByDescending { it.value("lastActivityAt") ?: it.value("createdAt") }.map { it.space() }
}

suspend fun ClientStore.spaceOverview(slug: String): SpaceOverview = withRemote {
    val data = get("/api/spaces/${slug.encodeURLParameter()}")
    val links = (data["links"] as? JsonArray).orEmpty().map {
        SpaceHomeLink(it.jsonObject.required("kind"), it.jsonObject.required("value"))
    }
    val space = data.space()
    val fallback = data.value("permission") == null && this@spaceOverview.owner
    SpaceOverview(if (fallback) space.copy(permission = "owner") else space, links)
}

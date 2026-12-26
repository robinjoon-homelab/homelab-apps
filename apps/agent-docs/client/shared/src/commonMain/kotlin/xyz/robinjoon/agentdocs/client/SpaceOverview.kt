package xyz.robinjoon.agentdocs.client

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

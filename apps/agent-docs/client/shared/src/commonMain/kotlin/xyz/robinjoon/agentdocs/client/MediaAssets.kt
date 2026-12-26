package xyz.robinjoon.agentdocs.client

import io.ktor.http.encodeURLPathPart

private fun String.mediaSegment(): String {
    require(isNotBlank() && this != "." && this != ".." && none { it in "/\\" || it.isISOControl() })
    return encodeURLPathPart()
}

suspend fun ClientStore.mediaBytes(document: String, asset: String) = withRemote {
    download("/api/documents/${document.mediaSegment()}/assets/${asset.mediaSegment()}/content")
}

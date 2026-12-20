package xyz.robinjoon.agentdocs.access.adapter.inbound.web

// OAuth는 지원하는 범위를 알린다. 실제 권한은 요청마다 공간별로 확인한다.
internal object OAuthScopes {
    val all = listOf("read", "comment", "edit")
}

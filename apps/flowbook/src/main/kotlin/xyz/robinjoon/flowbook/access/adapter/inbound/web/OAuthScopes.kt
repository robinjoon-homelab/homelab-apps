package xyz.robinjoon.flowbook.access.adapter.inbound.web

import xyz.robinjoon.flowbook.access.domain.Permission

internal object OAuthScopes {
    val all: List<String> = Permission.entries.map(Permission::wire)
}

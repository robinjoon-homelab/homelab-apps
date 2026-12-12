package xyz.robinjoon.agentdocs.access.adapter.outbound.persistence

import org.jetbrains.exposed.v1.jdbc.insert
import xyz.robinjoon.agentdocs.access.domain.user.User
import java.time.ZoneOffset

internal fun insertUser(user: User) {
    UsersTable.insert {
        it[id] = user.id.value
        it[githubId] = user.account.githubId
        it[login] = user.account.login
        it[displayName] = user.profile.name
        it[avatarUrl] = user.profile.avatarUrl
        it[lastSignedInAt] = user.lastSignedInAt.atOffset(ZoneOffset.UTC)
    }
}

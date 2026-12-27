package xyz.robinjoon.flowbook.access.adapter.outbound.persistence

import xyz.robinjoon.flowbook.access.domain.Grant
import xyz.robinjoon.flowbook.access.domain.Permission
import java.util.UUID

internal fun grantOf(
    permission: Permission,
    spaces: List<UUID>?,
): Grant = if (spaces == null) Grant.everywhere(permission) else Grant.within(permission, spaces.toSet())

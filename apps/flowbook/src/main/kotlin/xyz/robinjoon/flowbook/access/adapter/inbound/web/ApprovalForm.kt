package xyz.robinjoon.flowbook.access.adapter.inbound.web

import xyz.robinjoon.flowbook.access.domain.Grant
import xyz.robinjoon.flowbook.access.domain.InvalidAccessException
import xyz.robinjoon.flowbook.access.domain.Permission
import java.util.UUID

data class ApprovalForm(
    val request: UUID,
    val decision: String,
    val permission: String?,
    val range: String?,
    val space: List<UUID>?,
) {
    fun grant(): Grant {
        val permission = permission?.let(Permission::of) ?: throw InvalidAccessException("choose a permission")
        val spaces = space.orEmpty().toSet()
        return when (range) {
            SELECTED -> Grant.within(permission, spaces)
            ALL if spaces.isEmpty() -> Grant.everywhere(permission)
            else -> throw InvalidAccessException("choose either all spaces or the selected ones")
        }
    }

    companion object {
        const val APPROVE = "approve"
        const val DENY = "deny"
        const val ALL = "all"
        const val SELECTED = "selected"
    }
}

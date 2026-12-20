package xyz.robinjoon.agentdocs.client.ui.common

import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * "방금 전", "5분 전" style time for lists, falling back to the date after a week. Unparseable input is shown
 * as given, so a server format change degrades to raw text instead of failing.
 */
@OptIn(ExperimentalTime::class)
fun relativeTime(iso: String, nowMillis: Long = Clock.System.now().toEpochMilliseconds()): String {
    if (iso.isBlank()) return ""
    val at = runCatching { Instant.parse(iso).toEpochMilliseconds() }.getOrNull() ?: return iso
    val seconds = (nowMillis - at) / 1000
    return when {
        seconds < 60 -> "방금 전"
        seconds < 3_600 -> "${seconds / 60}분 전"
        seconds < 86_400 -> "${seconds / 3_600}시간 전"
        seconds < 7 * 86_400 -> "${seconds / 86_400}일 전"
        else -> iso.take(10)
    }
}

/** Status values the server uses, in the order the menus offer them. */
val DOCUMENT_STATUSES = listOf("draft", "in_review", "confirmed", "archived")

fun statusLabel(status: String): String = when (status) {
    "draft" -> "초안"
    "in_review" -> "검토 중"
    "confirmed" -> "확정"
    "archived" -> "보관"
    else -> status
}

fun permissionLabel(permission: String): String = when (permission) {
    "owner" -> "소유자"
    "edit" -> "편집"
    "comment" -> "댓글"
    "read" -> "읽기"
    else -> permission
}

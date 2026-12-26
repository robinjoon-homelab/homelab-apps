package xyz.robinjoon.agentdocs.application.model

import java.time.Instant
import java.util.UUID

// One entry of the activity log that every context appends to. kind is a dotted name such as "document.revised".
// createdCommentId is set only by the entry that created a comment, so deleting the comment can clear its excerpt.
data class ActivityRecord(
    val kind: String,
    val actor: ActivityActor,
    val subject: ActivitySubject,
    val summary: String,
    val at: Instant,
    val createdCommentId: UUID? = null,
)

package xyz.robinjoon.notionblog.blog.domain.post.block.content

import xyz.robinjoon.notionblog.blog.domain.post.block.inline.InlineContent
import xyz.robinjoon.notionblog.blog.domain.post.block.inline.LinkTarget

sealed interface SpecialBlockContent : BlockContent {
    @ConsistentCopyVisibility
    data class MeetingNotes private constructor(
        val title: String,
        val status: MeetingNotesStatus,
        val summary: List<InlineContent>,
        val notesReference: LinkTarget?,
    ) : SpecialBlockContent {
        constructor(
            title: String,
            status: MeetingNotesStatus,
            summary: Collection<InlineContent>,
            notesReference: LinkTarget?,
        ) : this(title, status, java.util.List.copyOf(summary), notesReference)

        fun copy(
            title: String = this.title,
            status: MeetingNotesStatus = this.status,
            summary: Collection<InlineContent> = this.summary,
            notesReference: LinkTarget? = this.notesReference,
        ): MeetingNotes = MeetingNotes(title, status, summary, notesReference)

        init {
            require(title.isNotBlank()) { "meeting notes title must not be blank" }
        }
    }
}

enum class MeetingNotesStatus {
    NOT_STARTED,
    IN_PROGRESS,
    COMPLETED,
    OTHER,
}

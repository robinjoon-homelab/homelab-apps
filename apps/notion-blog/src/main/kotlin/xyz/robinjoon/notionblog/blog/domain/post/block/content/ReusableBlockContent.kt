package xyz.robinjoon.notionblog.blog.domain.post.block.content

import xyz.robinjoon.notionblog.blog.domain.SourceDocumentRef
import xyz.robinjoon.notionblog.blog.domain.post.block.inline.InlineContent

sealed interface ReusableBlockContent : BlockContent {
    data class Synchronized(
        val origin: SynchronizedBlockOrigin?,
    ) : ReusableBlockContent

    @ConsistentCopyVisibility
    data class Template private constructor(
        val title: List<InlineContent>,
    ) : ReusableBlockContent {
        constructor(title: Collection<InlineContent> = emptyList()) : this(java.util.List.copyOf(title))

        fun copy(title: Collection<InlineContent> = this.title): Template = Template(title)
    }
}

data class SynchronizedBlockOrigin(
    val document: SourceDocumentRef,
    val blockExternalId: String,
) {
    init {
        require(blockExternalId.isNotBlank()) { "synchronized block origin id must not be blank" }
    }
}

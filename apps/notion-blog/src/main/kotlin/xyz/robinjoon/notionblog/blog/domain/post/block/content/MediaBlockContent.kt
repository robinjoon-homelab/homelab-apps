package xyz.robinjoon.notionblog.blog.domain.post.block.content

import xyz.robinjoon.notionblog.blog.domain.post.block.inline.InlineContent
import xyz.robinjoon.notionblog.blog.domain.post.block.media.MediaSource
import java.net.URI

enum class MediaType {
    IMAGE,
    VIDEO,
    AUDIO,
    FILE,
    PDF,
}

sealed interface MediaBlockContent : BlockContent {
    @ConsistentCopyVisibility
    data class Media private constructor(
        val mediaType: MediaType,
        val source: MediaSource,
        val fileName: String?,
        val caption: List<InlineContent>,
    ) : MediaBlockContent {
        constructor(
            mediaType: MediaType,
            source: MediaSource,
            fileName: String?,
            caption: Collection<InlineContent> = emptyList(),
        ) : this(mediaType, source, fileName, java.util.List.copyOf(caption))

        fun copy(
            mediaType: MediaType = this.mediaType,
            source: MediaSource = this.source,
            fileName: String? = this.fileName,
            caption: Collection<InlineContent> = this.caption,
        ): Media = Media(mediaType, source, fileName, caption)

        init {
            require(fileName?.isBlank() != true) { "media file name must not be blank" }
        }
    }

    @ConsistentCopyVisibility
    data class Bookmark private constructor(
        val url: URI,
        val caption: List<InlineContent>,
    ) : MediaBlockContent {
        constructor(
            url: URI,
            caption: Collection<InlineContent> = emptyList(),
        ) : this(url, java.util.List.copyOf(caption))

        fun copy(
            url: URI = this.url,
            caption: Collection<InlineContent> = this.caption,
        ): Bookmark = Bookmark(url, caption)
    }

    data class LinkPreview(
        val url: URI,
    ) : MediaBlockContent

    @ConsistentCopyVisibility
    data class Embed private constructor(
        val url: URI,
        val caption: List<InlineContent>,
    ) : MediaBlockContent {
        constructor(
            url: URI,
            caption: Collection<InlineContent> = emptyList(),
        ) : this(url, java.util.List.copyOf(caption))

        fun copy(
            url: URI = this.url,
            caption: Collection<InlineContent> = this.caption,
        ): Embed = Embed(url, caption)
    }
}

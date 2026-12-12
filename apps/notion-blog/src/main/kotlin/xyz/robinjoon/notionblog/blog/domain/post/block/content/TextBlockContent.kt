package xyz.robinjoon.notionblog.blog.domain.post.block.content

import xyz.robinjoon.notionblog.blog.domain.post.block.inline.InlineContent
import xyz.robinjoon.notionblog.blog.domain.post.block.media.MediaSource
import xyz.robinjoon.notionblog.blog.domain.post.block.style.ColorToken

sealed interface TextBlockContent : BlockContent {
    val richText: List<InlineContent>

    @ConsistentCopyVisibility
    data class Paragraph private constructor(
        override val richText: List<InlineContent>,
    ) : TextBlockContent {
        constructor(richText: Collection<InlineContent>) : this(java.util.List.copyOf(richText))

        fun copy(richText: Collection<InlineContent> = this.richText): Paragraph = Paragraph(richText)
    }

    @ConsistentCopyVisibility
    data class Heading private constructor(
        val level: HeadingLevel,
        override val richText: List<InlineContent>,
        val isToggleable: Boolean,
    ) : TextBlockContent {
        constructor(
            level: HeadingLevel,
            richText: Collection<InlineContent>,
            isToggleable: Boolean = false,
        ) : this(level, java.util.List.copyOf(richText), isToggleable)

        fun copy(
            level: HeadingLevel = this.level,
            richText: Collection<InlineContent> = this.richText,
            isToggleable: Boolean = this.isToggleable,
        ): Heading = Heading(level, richText, isToggleable)
    }

    @ConsistentCopyVisibility
    data class Quote private constructor(
        override val richText: List<InlineContent>,
    ) : TextBlockContent {
        constructor(richText: Collection<InlineContent>) : this(java.util.List.copyOf(richText))

        fun copy(richText: Collection<InlineContent> = this.richText): Quote = Quote(richText)
    }

    @ConsistentCopyVisibility
    data class Toggle private constructor(
        override val richText: List<InlineContent>,
    ) : TextBlockContent {
        constructor(richText: Collection<InlineContent>) : this(java.util.List.copyOf(richText))

        fun copy(richText: Collection<InlineContent> = this.richText): Toggle = Toggle(richText)
    }

    @ConsistentCopyVisibility
    data class Callout private constructor(
        override val richText: List<InlineContent>,
        val icon: BlockIcon?,
    ) : TextBlockContent {
        constructor(
            richText: Collection<InlineContent>,
            icon: BlockIcon?,
        ) : this(java.util.List.copyOf(richText), icon)

        fun copy(
            richText: Collection<InlineContent> = this.richText,
            icon: BlockIcon? = this.icon,
        ): Callout = Callout(richText, icon)
    }

    @ConsistentCopyVisibility
    data class Code private constructor(
        override val richText: List<InlineContent>,
        val language: String,
        val caption: List<InlineContent>,
    ) : TextBlockContent {
        constructor(
            richText: Collection<InlineContent>,
            language: String,
            caption: Collection<InlineContent> = emptyList(),
        ) : this(java.util.List.copyOf(richText), language, java.util.List.copyOf(caption))

        fun copy(
            richText: Collection<InlineContent> = this.richText,
            language: String = this.language,
            caption: Collection<InlineContent> = this.caption,
        ): Code = Code(richText, language, caption)

        init {
            require(language.isNotBlank()) { "code language must not be blank" }
        }
    }

    data class Equation(
        val expression: String,
    ) : TextBlockContent {
        override val richText: List<InlineContent> = emptyList()

        init {
            require(expression.isNotBlank()) { "equation expression must not be blank" }
        }
    }
}

enum class HeadingLevel {
    ONE,
    TWO,
    THREE,
    FOUR,
}

sealed interface BlockIcon {
    data class Emoji(
        val value: String,
    ) : BlockIcon {
        init {
            require(value.isNotBlank()) { "emoji icon must not be blank" }
        }
    }

    data class Media(
        val source: MediaSource,
    ) : BlockIcon

    data class Native(
        val name: String,
        val color: ColorToken?,
    ) : BlockIcon {
        init {
            require(name.isNotBlank()) { "native icon name must not be blank" }
        }
    }

    data class CustomEmoji(
        val externalId: String,
        val name: String,
        val source: MediaSource.External,
    ) : BlockIcon {
        init {
            require(externalId.isNotBlank()) { "custom emoji external id must not be blank" }
            require(name.isNotBlank()) { "custom emoji name must not be blank" }
        }
    }
}

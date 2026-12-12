package xyz.robinjoon.notionblog.blog.domain.post.block.content

import xyz.robinjoon.notionblog.blog.domain.post.block.inline.InlineContent

sealed interface ListBlockContent : BlockContent {
    val richText: List<InlineContent>

    @ConsistentCopyVisibility
    data class BulletedItem private constructor(
        override val richText: List<InlineContent>,
    ) : ListBlockContent {
        constructor(richText: Collection<InlineContent>) : this(java.util.List.copyOf(richText))

        fun copy(richText: Collection<InlineContent> = this.richText): BulletedItem = BulletedItem(richText)
    }

    @ConsistentCopyVisibility
    data class NumberedItem private constructor(
        override val richText: List<InlineContent>,
        val startNumber: Int,
        val displayFormat: NumberedListFormat,
        val startsNewList: Boolean,
    ) : ListBlockContent {
        constructor(
            richText: Collection<InlineContent>,
            startNumber: Int = 1,
            displayFormat: NumberedListFormat = NumberedListFormat.DECIMAL,
            startsNewList: Boolean = false,
        ) : this(java.util.List.copyOf(richText), startNumber, displayFormat, startsNewList)

        fun copy(
            richText: Collection<InlineContent> = this.richText,
            startNumber: Int = this.startNumber,
            displayFormat: NumberedListFormat = this.displayFormat,
            startsNewList: Boolean = this.startsNewList,
        ): NumberedItem = NumberedItem(richText, startNumber, displayFormat, startsNewList)

        init {
            require(startNumber > 0) { "numbered list start number must be positive" }
        }
    }

    @ConsistentCopyVisibility
    data class ToDoItem private constructor(
        override val richText: List<InlineContent>,
        val checked: Boolean,
    ) : ListBlockContent {
        constructor(
            richText: Collection<InlineContent>,
            checked: Boolean,
        ) : this(java.util.List.copyOf(richText), checked)

        fun copy(
            richText: Collection<InlineContent> = this.richText,
            checked: Boolean = this.checked,
        ): ToDoItem = ToDoItem(richText, checked)
    }
}

enum class NumberedListFormat {
    DECIMAL,
    LOWER_ALPHA,
    UPPER_ALPHA,
    LOWER_ROMAN,
    UPPER_ROMAN,
}

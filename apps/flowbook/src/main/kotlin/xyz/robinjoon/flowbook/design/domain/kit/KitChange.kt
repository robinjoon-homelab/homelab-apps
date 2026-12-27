package xyz.robinjoon.flowbook.design.domain.kit

import xyz.robinjoon.flowbook.design.domain.PartId

/** 초안만 바꾼다. 발행한 버전을 바꾸는 변경은 없다. */
sealed interface KitChange {
    data class AddToken(
        val token: Token,
    ) : KitChange

    data class ReplaceToken(
        val token: Token,
    ) : KitChange

    data class RemoveToken(
        val name: String,
    ) : KitChange

    data class AddPart(
        val part: Part,
    ) : KitChange

    data class ReplacePart(
        val part: Part,
    ) : KitChange

    data class RemovePart(
        val id: PartId,
    ) : KitChange
}

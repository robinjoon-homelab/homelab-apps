package xyz.robinjoon.flowbook.design.domain.kit

import xyz.robinjoon.flowbook.design.domain.PartId

/** 초안만 바꾼다. 발행한 버전을 바꾸는 변경은 없다. */
sealed interface KitChange {
    data class PutToken(
        val token: Token,
    ) : KitChange

    data class RemoveToken(
        val name: String,
    ) : KitChange

    /** 모양을 적지 않으면 있던 모양을 그대로 둔다. 쓰임새만 고칠 때 긴 HTML과 CSS를 다시 보내지 않아도 된다. */
    data class PutPart(
        val part: Part,
    ) : KitChange

    data class RemovePart(
        val id: PartId,
    ) : KitChange
}

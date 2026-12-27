package xyz.robinjoon.flowbook.design.application.service

import xyz.robinjoon.flowbook.design.domain.Role
import xyz.robinjoon.flowbook.design.domain.flow.screen.PieceKind

/** 예외의 조각을 적는 태그. [attribute]에 내용을 적고, 없으면 태그 안에 글자로 적는다. [roles]는 대신 써 볼 부품의 역할이다. */
internal enum class PieceForm(
    val kind: PieceKind,
    val attribute: String?,
    val roles: List<Role>,
) {
    TEXT(PieceKind.TEXT, null, listOf(Role.BODY, Role.HEADING)),
    ICON(PieceKind.ICON, "d", listOf(Role.MEDIA, Role.ACTION)),
    IMAGE(PieceKind.IMAGE, "src", listOf(Role.MEDIA)),
    SHAPE(PieceKind.SHAPE, "form", listOf(Role.MEDIA, Role.CHART)),
    VECTOR(PieceKind.VECTOR, "d", listOf(Role.CHART, Role.MEDIA)),
    BOX(PieceKind.BOX, "size", listOf(Role.GROUP, Role.LAYOUT)),
    ;

    val tag: String get() = name.lowercase()

    companion object {
        fun of(kind: PieceKind): PieceForm = entries.first { it.kind == kind }
    }
}

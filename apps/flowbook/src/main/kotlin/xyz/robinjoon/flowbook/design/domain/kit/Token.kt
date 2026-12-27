package xyz.robinjoon.flowbook.design.domain.kit

enum class TokenKind {
    COLOR,
    TEXT,
    SPACE,
    RADIUS,
    SHADOW,
}

data class Token(
    val name: String,
    val kind: TokenKind,
    val value: String,
    val usage: String,
)

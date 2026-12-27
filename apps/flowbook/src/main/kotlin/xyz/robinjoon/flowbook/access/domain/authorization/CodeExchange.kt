package xyz.robinjoon.flowbook.access.domain.authorization

import xyz.robinjoon.flowbook.access.domain.TokenHash

class CodeExchange(
    val clientId: String,
    val codeHash: TokenHash,
    val redirectUri: String,
    val verifier: String,
)

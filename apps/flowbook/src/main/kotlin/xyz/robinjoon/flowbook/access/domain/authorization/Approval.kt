package xyz.robinjoon.flowbook.access.domain.authorization

import xyz.robinjoon.flowbook.access.domain.Grant
import xyz.robinjoon.flowbook.access.domain.TokenHash

data class Approval(
    val login: String,
    val grant: Grant,
    val codeHash: TokenHash,
)

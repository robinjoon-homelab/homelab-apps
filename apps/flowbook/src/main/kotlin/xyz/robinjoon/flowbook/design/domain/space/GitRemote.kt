package xyz.robinjoon.flowbook.design.domain.space

import xyz.robinjoon.flowbook.design.domain.InvalidValueException

/** 주소를 적는 방식이 달라도 같은 저장소면 같은 값이 된다. 주소에 섞인 계정과 토큰은 버린다. */
@JvmInline
value class GitRemote private constructor(
    val value: String,
) {
    override fun toString(): String = value

    companion object {
        private val url = Regex("[a-z+]+://(?:[^/@]*@)?([^/:@]+)(?::\\d+)?/(.+)", RegexOption.IGNORE_CASE)
        private val scp = Regex("(?:[^/@:]+@)?([^/:@]+):([^/].*)")
        private val canonical = Regex("[^/\\s:@]+(?:/[^/\\s:@]+)+")

        fun of(address: String): GitRemote {
            val trimmed = address.trim()
            val (host, path) = (url.matchEntire(trimmed) ?: scp.matchEntire(trimmed))?.destructured ?: throw invalid()
            val value = "$host/${path.trimEnd('/').removeSuffix(".git")}".lowercase()
            return if (canonical.matches(value)) GitRemote(value) else throw invalid()
        }

        /** 저장한 주소는 지금 규칙에 맞지 않아도 읽는다. */
        fun stored(value: String): GitRemote = GitRemote(value)

        private fun invalid() = InvalidValueException("remote")
    }
}

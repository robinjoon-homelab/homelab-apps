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
            return stored("$host/${path.trimEnd('/').removeSuffix(".git")}".lowercase())
        }

        fun stored(value: String): GitRemote = if (canonical.matches(value)) GitRemote(value) else throw invalid()

        private fun invalid() = InvalidValueException("remote")
    }
}

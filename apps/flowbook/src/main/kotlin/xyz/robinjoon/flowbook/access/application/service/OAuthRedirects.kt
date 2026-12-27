package xyz.robinjoon.flowbook.access.application.service

/** 클라이언트에게 돌아가는 주소를 만든다. */
internal object OAuthRedirects {
    private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"

    fun build(
        redirectUri: String,
        parameters: List<Pair<String, String?>>,
    ): String {
        val query = parameters.mapNotNull { (name, value) -> value?.let { "$name=${encode(it)}" } }.joinToString("&")
        return redirectUri + (if ('?' in redirectUri) "&" else "?") + query
    }

    // java.net의 인코더는 코어에서 쓸 수 없고 공백을 +로 바꾼다.
    private fun encode(value: String): String =
        value.toByteArray().joinToString("") { byte ->
            val char = byte.toInt().toChar()
            if (char in UNRESERVED) char.toString() else "%%%02X".format(byte)
        }
}

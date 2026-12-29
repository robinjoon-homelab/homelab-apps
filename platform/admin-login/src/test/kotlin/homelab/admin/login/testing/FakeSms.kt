package homelab.admin.login.testing

import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSHeader
import com.nimbusds.jose.crypto.RSASSASigner
import com.nimbusds.jose.jwk.JWKSet
import com.nimbusds.jose.jwk.RSAKey
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.SignedJWT
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.time.Instant
import java.util.Date

/** 앱 서버가 부르는 SMS의 두 주소만 흉내 낸다. 브라우저가 거치는 화면은 시험이 직접 대신한다. */
class FakeSms {
    @Volatile var answer = Answer()

    /** SMS는 로그인을 시작할 때 받은 값을 토큰에 그대로 넣는다. */
    @Volatile var nonce = ""

    private val signingKey: RSAKey = RSAKeyGenerator(2048).keyID(KEY_ID).generate()
    private val server: HttpServer =
        HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
            createContext("/oauth2/token") { exchange -> exchange.exchangeCode() }
            createContext("/oauth2/jwks") { it.respond(200, JWKSet(signingKey.toPublicJWK()).toString()) }
            start()
        }

    fun settings(): Map<String, String> =
        mapOf(
            "app.central-login.app-id" to APP_ID,
            "app.central-login.redirect-uri" to REDIRECT_URI,
            "app.central-login.issuer" to ISSUER,
            "app.central-login.server-url" to "http://localhost:${server.address.port}",
            "app.central-login.admin-github-id" to ADMIN_GITHUB_ID,
        )

    private fun HttpExchange.exchangeCode() =
        if (answer.refused) {
            respond(400, """{"error":"access_denied"}""")
        } else {
            respond(200, """{"access_token":"a","token_type":"Bearer","expires_in":60,"id_token":"${idToken()}"}""")
        }

    private fun idToken(): String {
        val now = Instant.now()
        val claims =
            JWTClaimsSet
                .Builder()
                .issuer(answer.issuer)
                .audience(answer.audience)
                .subject("7b0c1c52-3f4e-4b7e-9d0a-0d1f2a3b4c5d")
                .claim("github_id", answer.githubId)
                .claim("preferred_username", answer.login)
                .claim("nonce", answer.nonce ?: nonce)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(60)))
                .build()
        val key = answer.key ?: signingKey
        val signed = SignedJWT(JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.keyID).build(), claims)
        signed.sign(RSASSASigner(key))
        return signed.serialize()
    }

    private fun HttpExchange.respond(
        status: Int,
        json: String,
    ) {
        requestBody.readAllBytes()
        val body = json.toByteArray()
        responseHeaders.add("Content-Type", "application/json")
        sendResponseHeaders(status, body.size.toLong())
        responseBody.use { it.write(body) }
    }

    class Answer(
        val githubId: String = ADMIN_GITHUB_ID,
        val login: String = "robinjoon",
        val refused: Boolean = false,
        forgery: Forgery = Forgery(),
    ) {
        val audience: String = forgery.audience
        val issuer: String = forgery.issuer
        val nonce: String? = forgery.nonce
        val key: RSAKey? = forgery.key
    }

    /** 진짜 SMS라면 보내지 않을 토큰을 만든다. */
    class Forgery(
        val audience: String = APP_ID,
        val issuer: String = ISSUER,
        val nonce: String? = null,
        val key: RSAKey? = null,
    )

    companion object {
        const val ISSUER = "https://sms.example.com"
        const val APP_ID = "contract-app"
        const val REDIRECT_URI = "https://app.example.com/callback"
        const val ADMIN_GITHUB_ID = "42"
        const val KEY_ID = "sms-key"
    }
}

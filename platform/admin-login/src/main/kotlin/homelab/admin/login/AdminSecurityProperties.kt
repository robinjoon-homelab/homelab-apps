package homelab.admin.login

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.security.crypto.password.PasswordEncoder

private const val BCRYPT_PREFIX = "{bcrypt}"

private const val BCRYPT_MAX_BYTES = 72

// 둘 중 하나라도 비어 있거나 쓸 수 없는 값이면 관리 화면을 닫는다.
@ConfigurationProperties("app.admin")
public class AdminSecurityProperties(
    public val username: String = "",
    private val password: String = "",
) {
    public val enabled: Boolean
        get() = closedReason == null

    // 사용자 저장소와 체인이 함께 닫히도록 여기서 정한다. 로그에 남으므로 값이나 길이를 담지 않는다.
    public val closedReason: String?
        get() =
            when {
                username.isBlank() || password.isBlank() -> "ADMIN_USERNAME or ADMIN_PASSWORD is not set"
                isPlaintextTooLong -> "ADMIN_PASSWORD is too long for BCrypt; store a {bcrypt} hash instead"
                else -> null
            }

    // 다른 {id} 접두사는 해당 인코더가 없을 수 있으므로 평문에 포함한다.
    public fun storedPassword(encoder: PasswordEncoder): String =
        if (password.startsWith(BCRYPT_PREFIX)) {
            password
        } else {
            requireNotNull(encoder.encode(password)) { "The password encoder returned no value." }
        }

    // BCrypt는 더 긴 입력을 예외로 거부하며, 그 예외는 애플리케이션 시작 자체를 멈춘다.
    private val isPlaintextTooLong: Boolean
        get() = !password.startsWith(BCRYPT_PREFIX) && password.toByteArray(Charsets.UTF_8).size > BCRYPT_MAX_BYTES
}

package xyz.robinjoon.tosstrading.trading.adapter.outbound.security

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatIllegalArgumentException
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.api.parallel.ResourceLock
import org.junit.jupiter.api.parallel.Resources
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import xyz.robinjoon.tosstrading.trading.application.model.SealedKeys
import xyz.robinjoon.tosstrading.trading.application.model.TossKeys
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID

class AesCredentialVaultTest {
    private val masterKey = randomKey(32)
    private val vault = AesCredentialVault(masterKey)
    private val keys = TossKeys("id-${UUID.randomUUID()}", "secret-${UUID.randomUUID()}")

    @Test
    fun `같은 키로 다시 시작해도 구분 문자와 한글을 포함한 두 값이 그대로 복원된다`() {
        val original = TossKeys("아이디:\u0000\n+/=", "비밀.🔑:\n".repeat(256))
        val stored = vault.seal(original)

        val restored = checkNotNull(AesCredentialVault(masterKey).open(stored))

        assertThat(restored.clientId).isEqualTo(original.clientId)
        assertThat(restored.clientSecret).isEqualTo(original.clientSecret)
    }

    @Test
    fun `같은 값을 두 번 저장해도 IV가 다르고 원문과 암호문을 객체 문자열에 표시하지 않는다`() {
        val first = vault.seal(keys)
        val second = vault.seal(keys)

        assertThat(first.envelope).startsWith("v1.").doesNotContain(keys.clientId, keys.clientSecret, masterKey)
        assertThat(bytesOf(first).copyOf(12)).isNotEqualTo(bytesOf(second).copyOf(12))
        assertThat(first.toString()).doesNotContain(first.envelope, keys.clientId, keys.clientSecret)
        assertThat(keys.toString()).doesNotContain(keys.clientId, keys.clientSecret)
        assertThat(vault.toString()).doesNotContain(masterKey)
    }

    @Test
    fun `키 길이와 표준 Base64 형식이 맞지 않으면 설정값을 노출하지 않고 생성 시 거부한다`() {
        val invalidKeys =
            listOf(
                randomKey(16),
                randomKey(24),
                randomKey(31),
                randomKey(33),
                masterKey.dropLast(1),
                masterKey + "\n",
                "_".repeat(43) + "=",
                "A".repeat(42) + "B=",
            )
        assertThatIllegalArgumentException().isThrownBy { AesCredentialVault("") }
        invalidKeys.forEach { value ->
            assertThatIllegalArgumentException()
                .isThrownBy { AesCredentialVault(value) }
                .withMessageNotContaining(value)
        }
    }

    @Test
    fun `알 수 없는 버전과 형식 오류 또는 너무 짧은 저장값을 거부한다`() {
        val envelope = vault.seal(keys).envelope
        listOf("", "v1.", "v1.!!!!", "v1.AAAA", "v1.A===", envelope + "\n", envelope.drop(3), envelope.replaceFirst("v1.", "v2."))
            .forEach { value -> assertThat(vault.open(SealedKeys(value))).isNull() }
    }

    @Test
    fun `IV와 암호문과 인증 태그 중 하나라도 손상되면 두 값 모두 반환하지 않는다`() {
        val bytes = bytesOf(vault.seal(keys))
        listOf(0, 12, bytes.lastIndex).forEach { position ->
            val changed = bytes.copyOf()
            changed[position] = (changed[position].toInt() xor 1).toByte()
            assertThat(vault.open(SealedKeys("v1." + Base64.getEncoder().encodeToString(changed)))).isNull()
        }
    }

    @Test
    @ExtendWith(OutputCaptureExtension::class)
    @ResourceLock(Resources.GLOBAL)
    fun `다른 서버 키로 열면 원문과 키와 암호문을 로그에 남기지 않고 실패한다`(output: CapturedOutput) {
        val stored = vault.seal(keys)
        val otherKey = randomKey(32)

        assertThat(AesCredentialVault(otherKey).open(stored)).isNull()
        assertThat(output.all)
            .contains("WARN", "AEADBadTagException")
            .doesNotContain(keys.clientId, keys.clientSecret, masterKey, otherKey, stored.envelope)
    }

    private fun bytesOf(keys: SealedKeys): ByteArray = Base64.getDecoder().decode(keys.envelope.removePrefix("v1."))

    private fun randomKey(size: Int): String = Base64.getEncoder().encodeToString(ByteArray(size).also(SecureRandom()::nextBytes))
}

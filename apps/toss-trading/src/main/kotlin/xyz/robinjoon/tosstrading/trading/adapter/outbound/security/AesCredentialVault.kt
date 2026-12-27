package xyz.robinjoon.tosstrading.trading.adapter.outbound.security

import org.slf4j.LoggerFactory
import xyz.robinjoon.tosstrading.trading.application.model.SealedKeys
import xyz.robinjoon.tosstrading.trading.application.model.TossKeys
import xyz.robinjoon.tosstrading.trading.application.port.output.CredentialVault
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

private const val VERSION = "v1."
private const val BINDING = "xyz.robinjoon.tosstrading/credentials/v1"
private const val IV_BYTES = 12
private const val TAG_BYTES = 16
private const val KEY_BYTES = 32
private const val KEY_TEXT_LENGTH = 44
private val base64Format = Regex("[A-Za-z0-9+/]+={0,2}")
private val log = LoggerFactory.getLogger(AesCredentialVault::class.java)

class AesCredentialVault(
    masterKey: String,
) : CredentialVault {
    private val key = readKey(masterKey)
    private val random = SecureRandom()

    override fun seal(keys: TossKeys): SealedKeys {
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = cipher(Cipher.ENCRYPT_MODE, iv)
        val payload = encode(keys)
        return try {
            SealedKeys(VERSION + Base64.getEncoder().encodeToString(iv + cipher.doFinal(payload)))
        } finally {
            payload.fill(0)
        }
    }

    override fun open(keys: SealedKeys): TossKeys? {
        if (!keys.envelope.startsWith(VERSION)) return null
        val bytes = decodeBase64(keys.envelope.removePrefix(VERSION)) ?: return null
        if (bytes.size < IV_BYTES + Int.SIZE_BYTES + TAG_BYTES) return null
        val cipher = cipher(Cipher.DECRYPT_MODE, bytes.copyOfRange(0, IV_BYTES))
        val payload =
            try {
                cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES)
            } catch (failure: AEADBadTagException) {
                log.warn("토스 인증 정보의 무결성 검사 실패 ({})", failure.javaClass.simpleName)
                return null
            }
        return try {
            decode(payload)
        } finally {
            payload.fill(0)
        }
    }

    private fun readKey(masterKey: String): SecretKeySpec {
        val bytes = masterKey.takeIf { it.length == KEY_TEXT_LENGTH }?.let(::decodeBase64)
        require(bytes != null && bytes.size == KEY_BYTES) { "인증 정보 암호화 키는 표준 Base64로 인코딩한 32바이트여야 합니다." }
        return SecretKeySpec(bytes, "AES").also { bytes.fill(0) }
    }

    private fun decodeBase64(text: String): ByteArray? {
        if (text.length % 4 != 0 || !base64Format.matches(text)) return null
        val bytes = Base64.getDecoder().decode(text)
        return bytes.takeIf { Base64.getEncoder().encodeToString(it) == text }
    }

    private fun cipher(
        mode: Int,
        iv: ByteArray,
    ): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, key, GCMParameterSpec(TAG_BYTES * Byte.SIZE_BITS, iv))
            updateAAD(BINDING.encodeToByteArray())
        }

    // 구분자가 인증 값에 섞여도 원래 두 값을 복원하도록 첫 필드의 바이트 길이를 함께 암호화한다.
    private fun encode(keys: TossKeys): ByteArray {
        val id = keys.clientId.encodeToByteArray()
        val secret = keys.clientSecret.encodeToByteArray()
        val buffer = ByteBuffer.allocate(Int.SIZE_BYTES + id.size + secret.size)
        buffer.putInt(id.size).put(id).put(secret)
        id.fill(0)
        secret.fill(0)
        return buffer.array()
    }

    private fun decode(payload: ByteArray): TossKeys? {
        val idSize = ByteBuffer.wrap(payload).int
        if (idSize !in 0..(payload.size - Int.SIZE_BYTES)) return null
        val boundary = Int.SIZE_BYTES + idSize
        return TossKeys(payload.decodeToString(Int.SIZE_BYTES, boundary), payload.decodeToString(boundary))
    }
}

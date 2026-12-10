package com.example.template.homelab.adapter.outbound.persistence

import com.example.template.homelab.domain.adapter.AdapterRuleViolation
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

internal class PostgresCredentialCipher(
    private val encodedKey: String?,
) {
    private val random = SecureRandom()

    fun encrypt(
        password: String,
        binding: String,
    ): String {
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val cipher = cipher(Cipher.ENCRYPT_MODE, nonce, binding)
        return Base64.getEncoder().encodeToString(nonce + cipher.doFinal(password.encodeToByteArray()))
    }

    fun decrypt(
        value: String,
        binding: String,
    ): String =
        try {
            val bytes = decodeCiphertext(value)
            val cipher = cipher(Cipher.DECRYPT_MODE, bytes.copyOfRange(0, NONCE_BYTES), binding)
            cipher.doFinal(bytes, NONCE_BYTES, bytes.size - NONCE_BYTES).decodeToString()
        } catch (failure: GeneralSecurityException) {
            throw invalidCredential(failure)
        }

    private fun cipher(
        mode: Int,
        nonce: ByteArray,
        binding: String,
    ): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, key(), GCMParameterSpec(TAG_BYTES * Byte.SIZE_BITS, nonce))
            updateAAD(binding.encodeToByteArray())
        }

    private fun key(): SecretKeySpec {
        val value = encodedKey.orEmpty()
        if (!keyFormat.matches(value)) throw unavailableKey()
        return SecretKeySpec(Base64.getDecoder().decode(value), "AES")
    }

    private fun decodeCiphertext(value: String): ByteArray {
        if (value.length % 4 != 0 || !ciphertextFormat.matches(value)) throw invalidCredential()
        val bytes = Base64.getDecoder().decode(value)
        if (bytes.size <= NONCE_BYTES + TAG_BYTES) throw invalidCredential()
        return bytes
    }

    private fun unavailableKey() = AdapterRuleViolation("output.connection.password", "서버의 자격 암호화 키 설정을 확인하세요.")

    private fun invalidCredential(cause: GeneralSecurityException? = null) =
        AdapterRuleViolation("output.connection.password", "등록 자격을 읽을 수 없습니다. 서버 키 또는 자격을 확인하세요.", cause)

    private companion object {
        const val NONCE_BYTES = 12
        const val TAG_BYTES = 16
        val keyFormat = Regex("[A-Za-z0-9+/]{43}=")
        val ciphertextFormat = Regex("[A-Za-z0-9+/]+={0,2}")
    }
}

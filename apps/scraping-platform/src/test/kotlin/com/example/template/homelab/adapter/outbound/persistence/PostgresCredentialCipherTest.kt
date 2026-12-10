package com.example.template.homelab.adapter.outbound.persistence

import com.example.template.homelab.domain.adapter.AdapterRuleViolation
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.Base64

class PostgresCredentialCipherTest {
    private val key = Base64.getEncoder().encodeToString(ByteArray(32) { 12 })

    @Test
    fun `each encryption uses a fresh nonce and binds ciphertext to its account`() {
        val cipher = PostgresCredentialCipher(key)
        val first = cipher.encrypt("fixture", "adapter:target")
        val second = cipher.encrypt("fixture", "adapter:target")

        assertThat(first).isNotEqualTo(second)
        assertThat(cipher.decrypt(second, "adapter:target")).isEqualTo("fixture")
        val error = assertThrows<AdapterRuleViolation> { cipher.decrypt(first, "adapter:other-target") }
        assertThat(error.field).isEqualTo("output.connection.password")
    }

    @Test
    fun `a missing key reports a password field problem before accepting an encryption`() {
        val error = assertThrows<AdapterRuleViolation> { PostgresCredentialCipher(null).encrypt("fixture", "adapter:target") }
        assertThat(error.field).isEqualTo("output.connection.password")
    }
}

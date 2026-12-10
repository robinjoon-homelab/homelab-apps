package com.example.template.homelab.adapter.outbound.persistence

import com.example.template.homelab.adapterSettings
import com.example.template.support.persistence.MigratedH2Database
import org.assertj.core.api.Assertions.assertThat
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.util.Base64
import java.util.UUID

class ExposedPostgresCredentialStoreTest {
    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `the same adapter and account rotate one reference without storing plaintext`(tls: Boolean) {
        MigratedH2Database().use { db ->
            val key = Base64.getEncoder().encodeToString(ByteArray(32) { 12 })
            val store = ExposedPostgresCredentialStore(key)
            val owner = UUID.randomUUID()
            val account = adapterSettings().output.externalConnection().copy(host = "PG.example", tls = tls)
            assertThat(account.accountKey()).isEqualTo("10:pg.example4:54323:lab6:sample${tls.toString().length}:$tls")
            val initial = db.inTransaction { store.put(owner, account, "initial-fixture") }
            val rotated = db.inTransaction { store.put(owner, account.copy(host = "pg.example"), "rotated-fixture") }
            val reopened = ExposedPostgresCredentialStore(key)

            assertThat(rotated).isEqualTo(initial)
            assertThat(db.inTransaction { reopened.password(initial, account) }).isEqualTo("rotated-fixture")
            assertThat(db.inTransaction { reopened.password(initial, account.copy(tls = !tls)) }).isNull()
            assertThat(db.inTransaction { reopened.password(initial, account.copy(tls = null)) }).isNull()
            assertThat(db.inTransaction { reopened.password(initial, account.copy(user = "other")) }).isNull()
            assertThat(db.inTransaction { reopened.password(initial.copy(adapterId = UUID.randomUUID()), account) }).isNull()

            val cipherText =
                db.inTransaction {
                    HomelabPostgresCredentials.selectAll().single()[HomelabPostgresCredentials.encryptedPassword]
                }
            assertThat(cipherText).doesNotContain("initial-fixture", "rotated-fixture")
        }
    }

    @Test
    fun `separate destination uses a separate reference and preserves the original credential`() {
        MigratedH2Database().use { db ->
            val store = ExposedPostgresCredentialStore(Base64.getEncoder().encodeToString(ByteArray(32) { 12 }))
            val owner = UUID.randomUUID()
            val source = adapterSettings().output.externalConnection()
            val changed = source.copy(database = "alternate")
            val initial = db.inTransaction { store.put(owner, source, "initial-fixture") }
            val alternate = db.inTransaction { store.put(owner, changed, "alternate-fixture") }

            assertThat(initial).isNotEqualTo(alternate)
            assertThat(db.inTransaction { store.password(initial, source) }).isEqualTo("initial-fixture")
            assertThat(db.inTransaction { store.password(alternate, changed) }).isEqualTo("alternate-fixture")
            assertThat(db.inTransaction { store.password(initial, changed) }).isNull()
        }
    }
}

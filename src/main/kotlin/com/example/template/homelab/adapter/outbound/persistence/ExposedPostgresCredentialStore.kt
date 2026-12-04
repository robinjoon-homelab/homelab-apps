package com.example.template.homelab.adapter.outbound.persistence

import com.example.template.homelab.application.port.output.PostgresCredentialStore
import com.example.template.homelab.domain.adapter.PostgresConnection
import com.example.template.homelab.domain.adapter.PostgresCredentialRef
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.andWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.util.UUID

class ExposedPostgresCredentialStore(
    encodedKey: String?,
) : PostgresCredentialStore {
    private val cipher = PostgresCredentialCipher(encodedKey)

    override fun find(
        adapterId: UUID,
        connection: PostgresConnection,
    ): PostgresCredentialRef? =
        byAccount(adapterId, connection.accountKey()).singleOrNull()?.let {
            PostgresCredentialRef(UUID.fromString(it[HomelabPostgresCredentials.id]), adapterId)
        }

    // Settings changes hold the owning adapter row lock until the credential and settings commit together.
    override fun put(
        adapterId: UUID,
        connection: PostgresConnection,
        password: String,
    ): PostgresCredentialRef {
        val existing = find(adapterId, connection)
        val reference = existing ?: PostgresCredentialRef(UUID.randomUUID(), adapterId)
        val account = connection.accountKey()
        val encrypted = cipher.encrypt(password, binding(reference, account))
        if (existing == null) {
            HomelabPostgresCredentials.insert {
                it[id] = reference.id.toString()
                it[HomelabPostgresCredentials.adapterId] = adapterId.toString()
                it[accountKey] = account
                it[encryptedPassword] = encrypted
            }
        } else {
            HomelabPostgresCredentials.update({ HomelabPostgresCredentials.id eq reference.id.toString() }) {
                it[encryptedPassword] = encrypted
            }
        }
        return reference
    }

    override fun password(
        reference: PostgresCredentialRef,
        connection: PostgresConnection,
    ): String? {
        val account = connection.accountKey()
        val match =
            byAccount(reference.adapterId, account)
                .andWhere { HomelabPostgresCredentials.id eq reference.id.toString() }
                .singleOrNull() ?: return null
        return cipher.decrypt(match[HomelabPostgresCredentials.encryptedPassword], binding(reference, account))
    }

    private fun byAccount(
        adapterId: UUID,
        account: String,
    ) = HomelabPostgresCredentials.selectAll().where {
        (HomelabPostgresCredentials.adapterId eq adapterId.toString()) and (HomelabPostgresCredentials.accountKey eq account)
    }

    private fun binding(
        reference: PostgresCredentialRef,
        account: String,
    ): String = "${reference.adapterId}:${reference.id}:$account"
}

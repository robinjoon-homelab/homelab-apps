package com.example.template.homelab.application.port.output

import com.example.template.homelab.domain.adapter.PostgresConnection
import com.example.template.homelab.domain.adapter.PostgresCredentialRef
import java.util.UUID

interface PostgresCredentialStore {
    fun find(
        adapterId: UUID,
        connection: PostgresConnection,
    ): PostgresCredentialRef?

    fun put(
        adapterId: UUID,
        connection: PostgresConnection,
        password: String,
    ): PostgresCredentialRef

    fun password(
        reference: PostgresCredentialRef,
        connection: PostgresConnection,
    ): String?
}

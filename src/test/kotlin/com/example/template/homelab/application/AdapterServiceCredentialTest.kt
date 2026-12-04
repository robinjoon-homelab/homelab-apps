package com.example.template.homelab.application

import com.example.template.homelab.adapterSettings
import com.example.template.homelab.application.port.output.AdapterRepository
import com.example.template.homelab.application.port.output.PostgresCredentialStore
import com.example.template.homelab.application.port.output.PostgresGateway
import com.example.template.homelab.application.service.AdapterService
import com.example.template.homelab.domain.adapter.AdapterRuleViolation
import com.example.template.homelab.domain.adapter.HomelabAdapter
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class AdapterServiceCredentialTest {
    private val adapters = mockk<AdapterRepository>()
    private val service = AdapterService(adapters, mockk<PostgresGateway>(), mockk<PostgresCredentialStore>(), fixedClock)

    @Test
    fun `changing TLS verification cannot reuse a legacy environment credential`() {
        val id = UUID.randomUUID()
        val settings = adapterSettings()
        val registered = settings.copy(output = settings.output.copy(connection = settings.output.connection.copy(tls = true)))
        val current = HomelabAdapter.create(id, registered, Instant.EPOCH)
        every { adapters.find(id) } returns current
        every { adapters.lock(id) } returns current

        val check = assertThrows<AdapterRuleViolation> { service.checkConnection(id, settings.output.connection, null) }
        val save = assertThrows<AdapterRuleViolation> { service.save(id, 1, settings, null) }

        assertThat(check.field).isEqualTo("output.connection.password")
        assertThat(save.field).isEqualTo("output.connection.password")
        assertThat(service.get(id).current.settings).isEqualTo(registered)
    }

    private companion object {
        val fixedClock: Clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)
    }
}
